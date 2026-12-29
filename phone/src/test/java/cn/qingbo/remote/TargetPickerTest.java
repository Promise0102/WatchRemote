package cn.qingbo.remote;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import static cn.qingbo.remote.PhoneRenderTest.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w412dp-h860dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TargetPickerTest {
    private ActivityController<PhoneActivity> controller;
    private PhoneActivity a;
    private Profile prefs;
    private TargetPicker picker;
    private static final String LEGADO="io.legado.app.release";
    @Before public void start(){
        controller=Robolectric.buildActivity(PhoneActivity.class).setup();a=controller.get();
        prefs=a.prefs;prefs.prefs.edit().clear().apply();a.render(false);picker=new TargetPicker(a);
    }
    @After public void close(){picker.close();controller.close();}
    @Test public void exactPackageAndAliasesTakePriorityOverLabelGuessing(){
        assertEquals(Wire.VIDEO,AppCatalog.category(AppCatalog.HONGGUO,"阅读"));
        assertEquals(Wire.VIDEO,AppCatalog.category("com.phoenix.read.oversea.gp","Drama"));
        assertTrue(AppCatalog.matches(AppCatalog.HONGGUO,"短剧","红果"));
        assertTrue(AppCatalog.matches("tv.danmaku.bili","哔哩哔哩","B 站"));
        assertTrue(AppCatalog.matches("com.kmxs.reader","免费小说","七猫"));
        assertEquals(Wire.BOOK,AppCatalog.category("com.qidian.QDReader","QD"));
        assertEquals(Wire.NONE,AppCatalog.category("unknown.viewer","小工具"));
        for(String id:new String[]{LEGADO,"io.legado.app","io.legado.app.releaseS","io.legado.app.yuedu",
                "com.legado.app","com.legado.app.releaseA","com.legado.app.release"}){
            assertEquals(Wire.BOOK,AppCatalog.category(id,"Reader"));
            assertTrue(AppCatalog.matches(id,"Reader","阅读"));
            assertTrue(AppCatalog.matches(id,"阅读","LEGADO"));
            assertEquals(Wire.NONE,prefs.active(id));
        }
        assertEquals(Wire.NONE,AppCatalog.category("io.legado.appclone","Viewer"));
    }
    @Test public void priorSelectionMigratesUntilExplicitlyCleared(){
        prefs.prefs.edit().putString("book.app","my.reader").putString("book.name","旧阅读器").apply();
        assertEquals(Set.of("my.reader"),prefs.targets(Wire.BOOK));
        assertEquals("旧阅读器",prefs.selectedLabel(Wire.BOOK));
        assertTrue(prefs.setTargets(Wire.BOOK,Map.of("my.reader","旧阅读器",LEGADO,"阅读")));
        Profile reloaded=new Profile(a);
        assertEquals(Wire.BOOK,reloaded.active(LEGADO));assertEquals(Wire.BOOK,reloaded.active("my.reader"));
        assertEquals("旧阅读器",reloaded.label(Wire.BOOK));assertEquals("阅读",reloaded.targetName(Wire.BOOK,LEGADO));
        assertTrue(reloaded.setTargets(Wire.BOOK,Map.of()));
        assertTrue(prefs.targets(Wire.BOOK).isEmpty());assertEquals("",prefs.target(Wire.BOOK));
        assertEquals(Wire.NONE,prefs.active(Profile.BOOK_PACKAGE));assertEquals(Wire.NONE,prefs.active(LEGADO));
        assertEquals(Wire.VIDEO,prefs.active(Profile.VIDEO_PACKAGE));
    }
    @Test public void rejectingCrossModeDuplicatesIsAtomicAndCaseSensitive(){
        assertTrue(prefs.setTargets(Wire.BOOK,Map.of("io.legado.app.releaseS","阅读",LEGADO,"阅读")));
        assertFalse(prefs.setTargets(Wire.VIDEO,Map.of(LEGADO,"冲突",AppCatalog.HONGGUO,"红果")));
        assertEquals(Wire.NONE,prefs.active(AppCatalog.HONGGUO));assertEquals(Wire.VIDEO,prefs.active(Profile.VIDEO_PACKAGE));
        assertEquals(Wire.NONE,prefs.active("io.legado.app.releases"));
        assertEquals(Wire.BOOK,prefs.active("io.legado.app.releaseS"));
    }
    @Test public void selectedThenHongguoThenKnownThenOtherApps(){
        List<TargetPicker.Entry> data=new ArrayList<>(List.of(new TargetPicker.Entry("A","sample.unrelated"),
                new TargetPicker.Entry("快手","com.smile.gifmaker"),new TargetPicker.Entry("短剧","com.phoenix.read"),
                new TargetPicker.Entry("抖音",Profile.VIDEO_PACKAGE)));
        TargetPicker.sort(data,Wire.VIDEO,prefs.targets(Wire.VIDEO));
        assertEquals(Profile.VIDEO_PACKAGE,data.get(0).pkg);assertEquals(AppCatalog.HONGGUO,data.get(1).pkg);
        assertEquals("com.smile.gifmaker",data.get(2).pkg);assertEquals("sample.unrelated",data.get(3).pkg);
    }
    private TargetPicker.Editor open(int mode,List<TargetPicker.Entry> entries){
        a.switchMode(mode);TargetPicker.Editor editor=picker.new Editor(mode);
        editor.sheet.show();editor.bind(entries);return editor;
    }
    @Test public void saveRequiresReviewAndKeepsSelectionsAcrossSearch() throws Exception{
        TargetPicker.Editor editor=open(Wire.VIDEO,List.of(new TargetPicker.Entry("抖音",Profile.VIDEO_PACKAGE),
                new TargetPicker.Entry("红果免费短剧",AppCatalog.HONGGUO),new TargetPicker.Entry("哔哩哔哩","tv.danmaku.bili"),
                new TargetPicker.Entry("快手","com.smile.gifmaker"),new TargetPicker.Entry("小红书","com.xingin.xhs")));
        editor.search.setText("红果");click(editor.list,"红果免费短剧，未选，com.phoenix.read");
        editor.search.setText("B站");click(editor.list,"哔哩哔哩，未选，tv.danmaku.bili");
        editor.search.setText("");assertEquals(3,editor.pending.size());
        View screen=editor.sheet.dialog.findViewById(android.R.id.content);
        draw(screen,824,1720,"phone-select-video");
        click(screen,"保存选择（3）");assertEquals(Wire.NONE,prefs.active(AppCatalog.HONGGUO));
        click(a.sheet.body,"继续选择");assertSame(editor.sheet,a.sheet);
        assertNotNull(find(editor.list,"红果免费短剧，已选，com.phoenix.read"));
        editor.save.performClick();click(a.sheet.body,"确认保存");
        assertEquals(Wire.VIDEO,prefs.active(AppCatalog.HONGGUO));assertEquals(Wire.VIDEO,prefs.active("tv.danmaku.bili"));
        assertEquals(Wire.NONE,prefs.active("com.smile.gifmaker"));
        click(content(a),"打开视频应用");assertNotNull(find(a.sheet.body,"管理目标应用"));
    }
    @Test public void twoLegadoBuildsAreIndependentAndCancelDoesNotChangeAnything() throws Exception{
        prefs.prefs.edit().putInt("theme",2).apply();
        TargetPicker.Editor editor=open(Wire.BOOK,List.of(new TargetPicker.Entry("阅读",LEGADO),
                new TargetPicker.Entry("阅读","io.legado.app.releaseS"),new TargetPicker.Entry("微信读书","com.tencent.weread"),
                new TargetPicker.Entry("七猫免费小说","com.kmxs.reader"),new TargetPicker.Entry("起点读书","com.qidian.QDReader")));
        editor.search.setText("Legado");click(editor.list,"阅读，未选，"+LEGADO);
        assertEquals(Map.of(LEGADO,"阅读"),editor.pending);
        editor.search.setText("");
        draw(editor.sheet.dialog.findViewById(android.R.id.content),824,1720,"phone-select-book");
        editor.sheet.close();assertEquals(Wire.NONE,prefs.active(LEGADO));
        assertEquals(Wire.BOOK,prefs.active(Profile.BOOK_PACKAGE));
    }
    @Test public void explicitMissingTargetsCanBeRemovedAndBlankSelectionStaysEmpty(){
        prefs.setTarget(Wire.BOOK,LEGADO,"阅读");
        TargetPicker.Editor editor=open(Wire.BOOK,List.of());
        click(editor.list,"阅读，已选，"+LEGADO);editor.save.performClick();click(a.sheet.body,"确认清空");
        assertTrue(prefs.targets(Wire.BOOK).isEmpty());assertEquals("未选择",prefs.selectedLabel(Wire.BOOK));
        assertNotNull(find(content(a),"选择阅读应用"));
    }
    @Test public void launcherFilterExcludesSamePackageTwiceAndOtherMode(){
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(String pkg:new String[]{AppCatalog.HONGGUO,AppCatalog.HONGGUO,Profile.BOOK_PACKAGE,a.getPackageName(),"com.android.settings"}){
            ResolveInfo found=new ResolveInfo();found.nonLocalizedLabel=pkg;
            ActivityInfo info=new ActivityInfo();info.enabled=true;info.exported=true;info.packageName=pkg;info.name=pkg+".Main";
            info.applicationInfo=new ApplicationInfo();info.applicationInfo.uid=15000;info.applicationInfo.packageName=pkg;
            info.applicationInfo.enabled=true;found.activityInfo=info;
            Shadows.shadowOf(a.getPackageManager()).addResolveInfoForIntent(launcher,found);
        }
        List<TargetPicker.Entry> visible=picker.load(Wire.VIDEO);
        assertEquals(1,visible.stream().filter(e->e.pkg.equals(AppCatalog.HONGGUO)).count());
        assertFalse(visible.stream().anyMatch(e->e.pkg.equals(a.getPackageName())||e.pkg.equals(Profile.BOOK_PACKAGE)||e.pkg.equals("com.android.settings")));
    }
}
