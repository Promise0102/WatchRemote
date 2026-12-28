package cn.qingbo.remote;

import android.app.Application;

/** Keeps state tied to the current application, never to an activity or service. */
public final class HandsetApplication extends Application {
    private Engine engine;
    synchronized Engine controls() {
        if(engine==null) engine=new Engine(this);
        return engine;
    }
}
