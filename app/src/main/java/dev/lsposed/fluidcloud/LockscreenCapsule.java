package dev.lsposed.fluidcloud;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.widget.FrameLayout;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import io.github.libxposed.api.XposedInterface;
import dev.howard.colorosenhance.diagnostics.DiagnosticPoint;

/**
 * Keeps the small capsule face displayed on the AOD, the lockscreen, the bouncer and through
 * the unlock transition.
 *
 * <p>Two things made the previous version replay an entry animation: every state flip ran a
 * hide/show cycle, and the pill was a child of the lockscreen view tree, so the lockscreen's
 * own fades and translations moved it. This version therefore
 * <ol>
 *   <li>shows and hides without any animation ({@link LockscreenCapsuleView});</li>
 *   <li>decides visibility in one place, with a delayed hide ({@link CapsuleVisibilityPolicy});</li>
 *   <li>hosts the pill in its own SystemUI window ({@link LockscreenCapsuleOverlay});</li>
 *   <li>reuses one pill instance across root attach/detach.</li>
 * </ol>
 */
final class LockscreenCapsule {
    private static final String[] ROOTS = {
            "com.android.systemui.shade.NotificationShadeWindowView",
            "com.android.systemui.statusbar.phone.NotificationShadeWindowView",
    };
    private static final String STATE_CONTROLLER = "com.android.systemui.statusbar.StatusBarStateControllerImpl";
    private static final String KEYGUARD_CONTROLLER = "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl";

    /** Independent SystemUI window, so the lockscreen's own view transitions cannot touch the pill. */
    static final boolean USE_OVERLAY_WINDOW = true;
    /**
     * Window types tried in order, first successful {@code addView} wins. 2024 =
     * {@code TYPE_NAVIGATION_BAR_PANEL} sits above the keyguard window; 2041 =
     * {@code TYPE_STATUS_BAR_ADDITIONAL}; 2026 = {@code TYPE_DISPLAY_OVERLAY}. All three are
     * hidden framework constants, hence the literals.
     */
    static final int[] OVERLAY_TYPES = {2024, 2041, 2026};
    /** AOD keeps the pill, dimmed; set false to leave the AOD untouched. */
    static final boolean SHOW_ON_AOD = true;
    /** Reduced opacity on AOD: an OLED panel holding a bright pill for hours burns in. */
    static final float AOD_ALPHA = 0.55f;
    /** Lockscreen-only downward nudge from the status-bar band, in dp. */
    private static final int LOCK_TOP_DP = 4;

    private final HookEntry module;
    private final ClassLoader loader;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Object> hookedRoots = Collections.newSetFromMap(new WeakHashMap<>());
    private final LockscreenCapsuleState state = new LockscreenCapsuleState();
    private final CapsuleVisibilityPolicy policy = new CapsuleVisibilityPolicy(this::apply);

    private FrameLayout root;
    private LockscreenCapsuleView capsule;
    private LockscreenCapsuleHost host;
    private CapsuleCoverImage cover;
    private BroadcastReceiver screenReceiver;
    private Context receiverContext;
    private PowerManager power;
    private KeyguardManager keyguard;

    LockscreenCapsule(HookEntry module, ClassLoader loader) {
        this.module = module;
        this.loader = loader;
    }

    void install() throws ReflectiveOperationException {
        hookRoots();
        if (!hookStateController()) hookKeyguardFallback();
    }

    // ---------------------------------------------------------------- state (reference route)

    private boolean hookStateController() {
        try {
            Class<?> controller = Reflect.type(loader, STATE_CONTROLLER);
            Method setState = Reflect.uniqueMethod(controller, method -> method.getName().equals("setState")
                    && method.getParameterCount() == 1 && method.getParameterTypes()[0] == int.class);
            Method setIsDozing = Reflect.uniqueMethod(controller, method -> method.getName().equals("setIsDozing")
                    && method.getParameterCount() == 1 && method.getParameterTypes()[0] == boolean.class);
            Method getState = Reflect.method(controller, "getState", int.class);
            module.hook(setState).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                // Read the state back: setState can be rejected, so the argument is not authoritative.
                state.statusBarState((int) Reflect.call(getState, chain.getThisObject()));
                applyVisibility();
                return result;
            });
            module.hook(setIsDozing).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                state.dozing((boolean) chain.getArg(0));
                applyVisibility();
                return result;
            });
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            module.info("Status-bar state controller unavailable; keyguard callback drives the lockscreen capsule");
            return false;
        }
    }

    private void hookKeyguardFallback() throws ReflectiveOperationException {
        Class<?> controller = Reflect.type(loader, KEYGUARD_CONTROLLER);
        Method changed = Reflect.method(controller, "notifyKeyguardState", void.class, boolean.class, boolean.class);
        module.hook(changed).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            state.keyguardShowing((boolean) chain.getArg(0));
            state.dozing(!interactive());
            applyVisibility();
            return result;
        });
    }

    private boolean interactive() {
        return power != null && power.isInteractive();
    }

    // ---------------------------------------------------------------- lockscreen root

    private void hookRoots() throws ReflectiveOperationException {
        Class<?> root = null;
        for (String name : ROOTS) {
            try {
                root = Reflect.type(loader, name);
                break;
            } catch (ClassNotFoundException ignored) { }
        }
        if (root == null || !FrameLayout.class.isAssignableFrom(root))
            throw new NoSuchMethodException("Lockscreen window root");
        for (var constructor : root.getDeclaredConstructors())
            module.hook(constructor).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                // Constructors chain into each other; only the first callback per instance mounts.
                if (chain.getThisObject() instanceof FrameLayout frame && hookedRoots.add(frame)) attach(frame);
                return result;
            });
    }

    private void attach(FrameLayout frame) {
        frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { mount(frame); }
            @Override public void onViewDetachedFromWindow(View view) { unmount(frame); }
        });
        // A root hooked after it was attached never receives the callback above.
        if (frame.isAttachedToWindow()) mount(frame);
    }

    // ---------------------------------------------------------------- mount / unmount

    private void mount(FrameLayout frame) {
        if (Looper.myLooper() != main.getLooper()) {
            main.post(() -> mount(frame));
            return;
        }
        if (host != null) return;
        Context context = frame.getContext();
        power = context.getSystemService(PowerManager.class);
        keyguard = context.getSystemService(KeyguardManager.class);
        if (power == null || keyguard == null) return;
        if (cover == null) {
            Context application = context.getApplicationContext();
            cover = new CapsuleCoverImage(application == null ? context : application, main,
                    this::faceChanged, module::info);
        }
        if (capsule == null) capsule = new LockscreenCapsuleView(context, module, cover);
        // The preference reload ran before this controller existed, so seed the face here.
        capsule.face(faceOptions());
        capsule.refreshChrome();
        root = frame;
        host = createHost(frame);
        if (host == null) { root = null; return; }
        registerScreenReceiver(context);
        // The state callbacks may not have arrived yet; trust the public keyguard API once.
        state.initializeFromKeyguard(keyguard.isKeyguardLocked());
        policy.replay();
        applyVisibility();
        updatePosition();
        // The native capsule height is only known once its adapter binds; re-centre once it has.
        main.postDelayed(this::refreshPosition, 1000);
        module.report(DiagnosticPoint.LOCK_KEEP, DiagnosticPoint.State.READY);
    }

    private void unmount(FrameLayout frame) {
        if (Looper.myLooper() != main.getLooper()) {
            main.post(() -> unmount(frame));
            return;
        }
        if (frame != root) return;
        policy.cancel();
        if (host != null) { host.remove(); host = null; }
        root = null;
        if (screenReceiver != null && receiverContext != null) {
            try { receiverContext.unregisterReceiver(screenReceiver); }
            catch (RuntimeException | LinkageError ignored) { }
        }
        screenReceiver = null;
        receiverContext = null;
    }

    /** Tries the elevated window first; the view-tree route is the capability-checked fallback. */
    private LockscreenCapsuleHost createHost(FrameLayout frame) {
        LockscreenCapsuleView view = capsule;
        if (view == null) return null;
        if (USE_OVERLAY_WINDOW) {
            for (int type : OVERLAY_TYPES) {
                try { return LockscreenCapsuleOverlay.attach(frame, view, type); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    module.info("Lock capsule window type " + type + " unavailable: " + unavailable);
                }
            }
            module.info("Lock capsule overlay unavailable; hosting the pill in the lockscreen view tree");
        }
        try { return LockscreenCapsuleChild.attach(frame, view); }
        catch (RuntimeException | LinkageError unavailable) {
            module.error("Lock capsule could not be attached", unavailable);
            return null;
        }
    }

    private void faceChanged() {
        LockscreenCapsuleView view = capsule;
        if (view != null) view.invalidateContent();
    }

    private void registerScreenReceiver(Context context) {
        if (screenReceiver != null) return;
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context receiverContext, Intent intent) {
                state.dozing(!interactive());
                applyVisibility();
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        screenReceiver = receiver;
        receiverContext = app;
    }

    // ---------------------------------------------------------------- visibility & layout

    void configurationChanged() {
        if (Looper.myLooper() != main.getLooper()) {
            main.post(this::configurationChanged);
            return;
        }
        LockscreenCapsuleView view = capsule;
        if (view == null) return;
        view.face(faceOptions());
        view.refreshChrome();
        applyVisibility();
        updatePosition();
    }

    /**
     * One entry point for every state fact. The policy decides, with the unlock delay and
     * without animation; the pill never toggles itself.
     */
    private void applyVisibility() {
        if (Looper.myLooper() != main.getLooper()) {
            main.post(this::applyVisibility);
            return;
        }
        if (!module.config.lockKeepEnabled()) {
            policy.hideNow();
            return;
        }
        policy.update(state.wantsVisible(true, SHOW_ON_AOD), state.dozing());
    }

    private void apply(boolean visible, boolean dozing) {
        LockscreenCapsuleView view = capsule;
        if (view == null) return;
        // AOD: dim the pill and freeze the wave, both restored the moment the screen wakes.
        view.setDim(dozing);
        view.setShownNow(visible);
        if (visible) updatePosition();
    }

    private void refreshPosition() {
        if (host == null) return;
        updatePosition();
    }

    /** The face keeps the persistent capsule's cover and wave geometry, with the wave on. */
    private PersistentCapsuleOptions faceOptions() {
        PersistentCapsuleOptions base = module.config.persistentCapsule();
        return new PersistentCapsuleOptions(true, base.widthDp(), base.landscape(), true,
                base.waveWidthPercent(), base.waveOffsetDp(), base.coverRevision(), base.coverCleared());
    }

    /**
     * The capsule sits in the status-bar band, the same slot the native capsule uses,
     * then follows the configured capsule-position offsets. Height and band are taken from
     * the persistent capsule so both pills share the same top distance, plus a fixed
     * downward nudge that applies to the lockscreen pill only.
     */
    private void updatePosition() {
        LockscreenCapsuleView view = capsule;
        LockscreenCapsuleHost target = host;
        if (view == null || target == null) return;
        Context context = view.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int width = module.config.persistentCapsule().widthPx(density, 0,
                context.getResources().getDisplayMetrics().widthPixels);
        int baseline = module.nativeCapsuleHeight();
        if (baseline <= 0) baseline = Math.round(CapsuleSize.DEFAULT_HEIGHT_DP * density);
        int height = module.config.capsuleSize().heightPx(baseline, density,
                Math.max(baseline, statusBarHeight(context)));
        boolean landscape = context.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        CapsulePosition position = module.config.capsulePosition(landscape);
        int top = Math.max(0, (target.topInset() - height) / 2)
                + Math.round((position.verticalDp() + LOCK_TOP_DP) * density);
        view.resize(width, height);
        target.layout(Math.round(position.horizontalDp() * density), top, width, height);
    }

    private static int statusBarHeight(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
                : Math.round(24 * context.getResources().getDisplayMetrics().density);
    }
}
