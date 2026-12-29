package cn.qingbo.remote;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Installed-app suggestions only. A match here never grants permission to control a package. */
final class AppCatalog {
    private AppCatalog(){}
    static final String HONGGUO="com.phoenix.read";
    static final String DOUYIN_LITE="com.ss.android.ugc.aweme.lite";
    private static final Map<String,String> VIDEO=new HashMap<>(), BOOK=new HashMap<>();
    private static final Pattern VIDEO_NAME=Pattern.compile("抖音|短剧|红果|视频|快手|哔哩|b站|bilibili|小红书|爱奇艺|优酷|芒果tv|tiktok|youtube");
    private static final Pattern BOOK_NAME=Pattern.compile("阅读|小说|读书|看书|书城|书架|书屋|书旗|漫画|掌阅|起点|七猫|纵横|晋江|kindle|legado|moon\\+reader");
    static {
        VIDEO.put(HONGGUO,"红果 免费短剧 红果短剧 hongguo");
        VIDEO.put("com.phoenix.read.oversea.gp","红果短剧 红果海外版 hongguo");
        VIDEO.put(Profile.VIDEO_PACKAGE,"抖音 douyin");
        VIDEO.put(DOUYIN_LITE,"抖音极速版 douyin lite");
        VIDEO.put("com.smile.gifmaker","快手 kuaishou");
        VIDEO.put("com.kuaishou.nebula","快手极速版 kuaishou lite");
        VIDEO.put("tv.danmaku.bili","哔哩哔哩 b站 bilibili");
        VIDEO.put("com.bilibili.app.in","哔哩哔哩国际版 b站 bilibili");
        VIDEO.put("com.xingin.xhs","小红书 xhs xiaohongshu rednote");
        VIDEO.put("com.ss.android.article.video","西瓜视频 xigua");
        VIDEO.put("com.baidu.haokan","好看视频 haokan");
        VIDEO.put("com.tencent.qqlive","腾讯视频 tengxun");
        VIDEO.put("com.qiyi.video","爱奇艺 iqiyi");
        VIDEO.put("com.youku.phone","优酷视频 youku");
        VIDEO.put("com.hunantv.imgo.activity","芒果tv mangotv");
        BOOK.put(Profile.BOOK_PACKAGE,"番茄小说 番茄免费小说 fanqie");
        BOOK.put("com.kmxs.reader","七猫小说 七猫免费小说 qimao");
        BOOK.put("com.qidian.qdreader","起点读书 起点中文网 qidian");
        BOOK.put("com.tencent.weread","微信读书 微信阅读 weread");
        BOOK.put("com.qq.reader","qq阅读");
        BOOK.put("com.chaozh.ireaderfree","掌阅 ireader");
        BOOK.put("com.jjwxc.reader","晋江小说阅读 晋江文学城 jinjiang");
        BOOK.put("com.shuqi.controller","书旗小说 shuqi");
        BOOK.put("com.zongheng.reader","纵横小说 zongheng");
        BOOK.put("com.douban.book.reader","豆瓣阅读 douban");
        BOOK.put("com.ushaqi.zhuishushenqi","追书神器");
        BOOK.put("com.ophone.reader.ui","咪咕悦看 咪咕阅读");
        BOOK.put("com.faloo.bookreader4android","飞卢小说 faloo");
        BOOK.put("com.sfacg","菠萝包轻小说 sf轻小说");
    }
    private static boolean isLegado(String id){
        return id.equals("io.legado.app")||id.startsWith("io.legado.app.")
                ||id.equals("com.legado.app")||id.startsWith("com.legado.app.");
    }
    private static boolean isHongguo(String id){
        return id.equals(HONGGUO)||id.equals("com.phoenix.read.oversea.gp");
    }
    private static String clean(String value){
        return value.toLowerCase(Locale.ROOT).replace(" ","").replace("　","").trim();
    }
    static int category(String pkg,String label){
        String id=pkg.toLowerCase(Locale.ROOT);
        if(VIDEO.containsKey(id))return Wire.VIDEO;
        if(isLegado(id)||BOOK.containsKey(id))return Wire.BOOK;
        String name=clean(label);
        if(VIDEO_NAME.matcher(name).find())return Wire.VIDEO;
        if(BOOK_NAME.matcher(name).find())return Wire.BOOK;
        return Wire.NONE;
    }
    static int rank(String pkg,String label,int mode){
        String id=pkg.toLowerCase(Locale.ROOT);
        if((mode==Wire.VIDEO&&isHongguo(id))||(mode==Wire.BOOK&&isLegado(id)))return 0;
        if((mode==Wire.VIDEO?VIDEO:BOOK).containsKey(id))return 1;
        return category(pkg,label)==mode?2:3;
    }
    static boolean matches(String pkg,String label,String query){
        String q=clean(query),id=pkg.toLowerCase(Locale.ROOT);
        if(q.isEmpty()||id.contains(q)||clean(label).contains(q))return true;
        String keywords=isLegado(id)?"阅读 阅读3.0 开源阅读 legado yuedu":VIDEO.get(id);
        if(keywords==null)keywords=BOOK.get(id);
        return keywords!=null&&clean(keywords).contains(q);
    }
}
