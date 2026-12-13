package dev.lsposed.fluidcloud;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=36,manifest=Config.NONE)
public class CapsuleWaveTest {
    private MediaWaveStyle style()throws Exception{
        var layers=new JSONArray();
        for(int i=0;i<6;i++)layers.put(new JSONObject("""
          {"ks":{"p":{"k":[%s,36,0]},"o":{"k":100}},"shapes":[{"ty":"gr","it":[
           {"ty":"rc","s":{"a":1,"k":[{"s":[6,6]},{"s":[6,43]}]}},
           {"ty":"fl","c":{"k":[1,1,1,1]},"o":{"k":80}}]}]}
          """.formatted(10+i*10)));
        return MediaWaveStyle.from(new JSONObject().put("w",72).put("h",72).put("layers",layers));
    }

    @Test public void oemProportionsSurviveACapsuleSizedContentBox()throws Exception{
        var plan=CapsuleWave.plan(style(),60,20,2f);
        assertNotNull(plan);assertEquals(6,plan.count());
        for(var bar:plan.bars()){
            assertTrue("bar stays inside the pill",Math.abs(bar.center())+bar.width()/2f<=30f);
            assertEquals(6/72f*20,bar.width(),.01f);
            assertEquals(6/72f*20,bar.min(),.01f);
            assertEquals(43/72f*20,bar.max(),.01f);
            assertEquals(204,bar.opacity());
        }
    }

    @Test public void aFirmwareWithoutTheVoicePrintAssetKeepsTheNativeShape()throws Exception{
        var plan=CapsuleWave.plan(null,60,20,2f);
        assertNotNull(plan);assertEquals(MediaWaveLevels.COUNT,plan.count());
        float widest=0;
        for(var bar:plan.bars()){
            assertEquals(6/72f*20,bar.width(),.01f);
            assertEquals(43/72f*20,bar.max(),.01f);
            widest=Math.max(widest,Math.abs(bar.center())+bar.width()/2f);
        }
        assertTrue(widest<60);
    }

    @Test public void barsShrinkInsteadOfOverflowingANarrowCapsule()throws Exception{
        var plan=CapsuleWave.plan(style(),16,20,2f);
        assertNotNull(plan);
        float widest=0;
        for(var bar:plan.bars())widest=Math.max(widest,Math.abs(bar.center())+bar.width()/2f);
        assertTrue(widest<=8f);
        assertTrue(plan.bars().getFirst().width()>0);
    }

    @Test public void tallBarsAreClippedByTheCapsuleHeight()throws Exception{
        var plan=CapsuleWave.plan(style(),60,10,2f);
        assertNotNull(plan);
        for(var bar:plan.bars())assertTrue(bar.max()<=10f);
    }

    @Test public void aCoverSlotSitsLeftOfTheWaveWithoutClippingThePillEnds()throws Exception{
        float width=216,height=84,density=3;
        var row=CapsuleWave.row(style(),width,height,density,true);
        assertNotNull(row);assertTrue(row.hasCover());
        float coverRight=row.coverLeft()+row.coverSide();
        assertTrue(row.coverLeft()>=height*.24f-0.01f);
        assertTrue(coverRight<=width);
        float firstBar=Float.MAX_VALUE,lastBar=0;
        for(var bar:row.bars().bars()){
            firstBar=Math.min(firstBar,row.barsCenter()+bar.center()-bar.width()/2f);
            lastBar=Math.max(lastBar,row.barsCenter()+bar.center()+bar.width()/2f);
        }
        assertTrue("bars start right of the cover",firstBar>coverRight);
        assertTrue("bars stay inside the pill",lastBar<=width-height*.24f+0.01f);
        assertEquals(CapsuleWave.coverRadius(row.coverSide()),row.coverSide()*.30f,1e-6f);
    }

    @Test public void withoutACoverTheWaveStaysCentred()throws Exception{
        var row=CapsuleWave.row(style(),216,84,3,false);
        assertNotNull(row);assertFalse(row.hasCover());
        assertEquals(108,row.barsCenter(),1e-6f);
        float mid=0;
        for(var bar:row.bars().bars())mid+=row.barsCenter()+bar.center();
        assertEquals(108,mid/row.bars().count(),.01f);
    }

    @Test public void aNarrowCapsuleKeepsBothSlotsVisible()throws Exception{
        var row=CapsuleWave.row(style(),96,84,3,true);
        assertNotNull(row);
        assertTrue(row.coverSide()>0);
        assertTrue(row.coverLeft()+row.coverSide()<96);
        assertTrue(row.barsCenter()-row.bars().bars().getFirst().width()>row.coverLeft()+row.coverSide()-1);
    }

    @Test public void theWidthControlStretchesAndCompressesTheCluster()throws Exception{
        var stock=CapsuleWave.row(style(),216,84,3,false);
        var wide=CapsuleWave.row(style(),216,84,3,false,200,0f);
        var narrow=CapsuleWave.row(style(),216,84,3,false,50,0f);
        assertTrue(wide.bars().width()>stock.bars().width());
        assertTrue(narrow.bars().width()<stock.bars().width());
        assertEquals(stock.bars().width(),CapsuleWave.row(style(),216,84,3,false,100,0f).bars().width(),.01f);
        assertTrue(wide.bars().width()<=216);
    }

    @Test public void thePositionControlShiftsTheClusterButStaysInsideThePill()throws Exception{
        float width=216,height=84;
        var centred=CapsuleWave.row(style(),width,height,3,false);
        var right=CapsuleWave.row(style(),width,height,3,false,100,40f);
        var left=CapsuleWave.row(style(),width,height,3,false,100,-40f);
        assertTrue(right.barsCenter()>centred.barsCenter());
        assertTrue(left.barsCenter()<centred.barsCenter());
        for(var row:new Object[]{CapsuleWave.row(style(),width,height,3,false,100,900f),
                CapsuleWave.row(style(),width,height,3,false,100,-900f)}){
            var shift=(CapsuleWave.Row)row;
            float first=shift.barsCenter()+shift.bars().bars().getFirst().center()-shift.bars().bars().getFirst().width()/2f;
            float last=shift.barsCenter()+shift.bars().bars().getLast().center()+shift.bars().bars().getLast().width()/2f;
            assertTrue(first>=0);assertTrue(last<=width);
        }
    }

    @Test public void aShiftedWaveNeverCoversTheAlbumArtwork()throws Exception{
        var row=CapsuleWave.row(style(),216,84,3,true,100,-900f);
        assertNotNull(row);
        float coverRight=row.coverLeft()+row.coverSide();
        float first=Float.MAX_VALUE;
        for(var bar:row.bars().bars())first=Math.min(first,row.barsCenter()+bar.center()-bar.width()/2f);
        assertTrue(first>=coverRight);
        var wide=CapsuleWave.row(style(),216,84,3,true,200,-900f);
        float widest=Float.MAX_VALUE;
        for(var bar:wide.bars().bars())widest=Math.min(widest,wide.barsCenter()+bar.center()-bar.width()/2f);
        assertTrue(widest>=wide.coverLeft()+wide.coverSide());
        assertTrue(wide.bars().width()<=216-wide.coverLeft()-wide.coverSide());
    }

    @Test public void theEmptyCoverSlotStaysVisibleOnBothPillColours() {
        assertEquals(0x2D141414, CapsuleWave.coverPlaceholder(0xFF141414));
        assertEquals(0x2DFFFFFF, CapsuleWave.coverPlaceholder(0xFFFFFFFF));
        // An opaque pill colour is assumed when the contrast colour carries no alpha.
        assertEquals(0x2DFFFFFF, CapsuleWave.coverPlaceholder(0x00FFFFFF));
        // A translucent contrast colour never disappears completely.
        assertEquals(0x12FFFFFF, CapsuleWave.coverPlaceholder(0x64FFFFFF));
        assertEquals(12, CapsuleWave.coverPlaceholder(0x10FFFFFF) >>> 24);
    }

    @Test public void theEmptyCoverSlotEdgeIsStrongerThanItsFill() {
        assertEquals(0x6B141414, CapsuleWave.coverPlaceholderEdge(0xFF141414));
        assertEquals(0x6BFFFFFF, CapsuleWave.coverPlaceholderEdge(0xFFFFFFFF));
        assertEquals(0x6BFFFFFF, CapsuleWave.coverPlaceholderEdge(0x00FFFFFF));
        assertEquals(0x2AFFFFFF, CapsuleWave.coverPlaceholderEdge(0x64FFFFFF));
        assertEquals(28, CapsuleWave.coverPlaceholderEdge(0x10FFFFFF) >>> 24);
        for (int tint : new int[]{0xFF141414, 0xFFFFFFFF, 0x64FFFFFF}) {
            assertTrue("the edge reads as a border, not a fill",
                    (CapsuleWave.coverPlaceholderEdge(tint) >>> 24) > (CapsuleWave.coverPlaceholder(tint) >>> 24));
            assertEquals("the edge keeps the capsule colour", tint & 0x00FFFFFF,
                    CapsuleWave.coverPlaceholderEdge(tint) & 0x00FFFFFF);
        }
    }

    @Test public void idleMotionStaysBoundedAndDiffersBetweenBarsAndFrames() {
        float[] first=new float[6];
        boolean moved=false, varied=false;
        for(int frame=0;frame<1800;frame++){
            long time=frame*CapsuleWave.FRAME_MS;
            for(int i=0;i<6;i++){
                float level=CapsuleWave.idle(i,6,time);
                assertTrue(Float.isFinite(level));
                assertTrue(level>0f&&level<1f);
                if(frame==0)first[i]=level;
                else if(Math.abs(level-first[i])>.05f)moved=true;
                if(i>0&&Math.abs(level-first[i])>.02f)varied=true;
            }
        }
        assertTrue(moved);assertTrue(varied);
    }

    @Test public void idleMotionIsDeterministicForTheSameTime() {
        assertEquals(CapsuleWave.idle(3,6,12345),CapsuleWave.idle(3,6,12345),0f);
        assertNotEquals(CapsuleWave.idle(3,6,12345),CapsuleWave.idle(3,6,12745),0f);
        assertEquals(0f,CapsuleWave.idle(0,0,1000),0f);
    }

    @Test public void approachEasesTowardTheTargetWithoutOvershoot() {
        float value=0f;
        for(int i=0;i<40;i++)value=CapsuleWave.approach(value,1f);
        assertTrue(value>0f&&value<=1f);
        assertEquals(.32f,CapsuleWave.approach(0f,1f),1e-6f);
        assertEquals(0f,CapsuleWave.approach(0f,0f),0f);
    }
}
