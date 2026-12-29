package cn.qingbo.remote;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Profile {
    static final String VIDEO_PACKAGE = "com.ss.android.ugc.aweme";
    static final String BOOK_PACKAGE = "com.dragon.read";
    final SharedPreferences prefs;

    Profile(Context context) { prefs = context.getSharedPreferences("controls", Context.MODE_PRIVATE); }
    static String key(int mode, String field) { return (mode == Wire.BOOK ? "book." : "video.") + field; }
    int mode() { return prefs.getInt("mode", Wire.VIDEO) == Wire.BOOK ? Wire.BOOK : Wire.VIDEO; }
    boolean classic() { return prefs.getBoolean("classic", false); }
    String address() { return prefs.getString("peer", ""); }
    String peerName() { return prefs.getString("peer.name", "手表"); }
    boolean enabled() { return prefs.getBoolean("enabled", false); }
    boolean follow() { return prefs.getBoolean("follow", true); }
    String target(int mode) { return prefs.getString(key(mode, "app"), mode == Wire.BOOK ? BOOK_PACKAGE : VIDEO_PACKAGE); }
    String label(int mode) { return prefs.getString(key(mode, "name"), mode == Wire.BOOK ? "番茄小说" : "抖音"); }
    // Old installations store just one target per mode. Read it until the first explicit save.
    Set<String> targets(int mode) {
        Set<String> saved=prefs.getStringSet(key(mode,"targets"),null);
        if(saved!=null)return Collections.unmodifiableSet(saved);
        String single=target(mode);
        return single.isEmpty()?Collections.emptySet():Collections.singleton(single);
    }
    String targetName(int mode,String pkg){
        return pkg.equals(target(mode))?label(mode):prefs.getString(key(mode,"label."+pkg),pkg);
    }
    String selectedLabel(int mode){
        int count=targets(mode).size();
        return count==0?"未选择":count==1?label(mode):count+" 个已选";
    }
    int active(String pkg) {
        if (pkg == null || pkg.isEmpty()) return Wire.NONE;
        if (targets(Wire.VIDEO).contains(pkg)) return Wire.VIDEO;
        if (targets(Wire.BOOK).contains(pkg)) return Wire.BOOK;
        return Wire.NONE;
    }
    int interval(int mode) {
        return Motion.bound(prefs.getInt(key(mode, "interval"), mode == Wire.BOOK ? 25 : 12),
                Wire.MIN_SECONDS, Wire.MAX_SECONDS);
    }
    void interval(int mode, int seconds) {
        if (Wire.interval(seconds)) prefs.edit().putInt(key(mode,"interval"), seconds).apply();
    }
    int rest() { return Motion.bound(prefs.getInt("rest", 20), 1, 120); }
    Motion motion(int mode) {
        boolean book = mode == Wire.BOOK;
        return new Motion(book ? prefs.getInt(key(mode, "method"), Motion.HORIZONTAL) : Motion.VERTICAL,
                prefs.getInt(key(mode, "distance"), book ? 60 : 55),
                prefs.getInt(key(mode, "duration"), book ? 240 : 210),
                prefs.getInt(key(mode, "line"), book ? 50 : 46),
                prefs.getInt(key(mode, "margin"), 16),
                prefs.getBoolean(key(mode, "reverse"), false));
    }
    void save(int mode, Motion m) {
        prefs.edit().putInt(key(mode, "method"), m.method).putInt(key(mode, "distance"), m.distance)
                .putInt(key(mode, "duration"), m.millis).putInt(key(mode, "line"), m.line)
                .putInt(key(mode, "margin"), m.margin).putBoolean(key(mode, "reverse"), m.reversed).apply();
    }
    void setTarget(int mode, String pkg, String label) {
        setTargets(mode,Collections.singletonMap(pkg,label));
    }
    boolean setTargets(int mode,Map<String,String> choices){
        if(mode!=Wire.VIDEO&&mode!=Wire.BOOK)return false;
        Set<String> other=targets(1-mode);
        for(String pkg:choices.keySet()){
            if(pkg==null||pkg.isEmpty()||other.contains(pkg)||choices.get(pkg)==null)return false;
        }
        String primary=target(mode);
        if(!choices.containsKey(primary))primary=choices.isEmpty()?"":choices.keySet().iterator().next();
        SharedPreferences.Editor edit=prefs.edit();
        for(String old:targets(mode))edit.remove(key(mode,"label."+old));
        for(Map.Entry<String,String> entry:choices.entrySet())
            if(!primary.equals(entry.getKey()))edit.putString(key(mode,"label."+entry.getKey()),entry.getValue());
        edit.putStringSet(key(mode,"targets"),new HashSet<>(choices.keySet()))
                .putString(key(mode,"app"),primary)
                .putString(key(mode,"name"),primary.isEmpty()?"未选择":choices.get(primary)).apply();
        return true;
    }
    String method(int mode) {
        Motion m = motion(mode);
        return new String[]{"上下滑动", "左右滑动", "点击左右两侧", "点击上下两侧"}[m.method]
                + (m.reversed ? " · 反向" : "");
    }
    void count(int mode) {
        String k = key(mode, "count");
        prefs.edit().putLong(k, prefs.getLong(k, 0L) + 1).apply();
    }
    String countLabel(int mode) {
        return String.format(Locale.CHINA, "%,d", prefs.getLong(key(mode,"count"),0L));
    }
}
