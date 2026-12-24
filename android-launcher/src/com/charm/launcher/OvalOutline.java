package com.charm.launcher;

import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;

public class OvalOutline extends ViewOutlineProvider {
    @Override
    public void getOutline(View v, Outline o) {
        o.setOval(0, 0, v.getWidth(), v.getHeight());
    }
}
