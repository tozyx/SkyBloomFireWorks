package com.tozyx.skybloom.client.guide;

/** Keep key handling on the client tick and interpolate the tooltip on every frame. */
final class GuideHold {
    private float previous, current;

    void reset() { previous=current=0; }
    boolean empty() { return previous==0 && current==0; }

    boolean tick(boolean down) {
        previous=current;
        if (!down) {
            current=Math.max(0,current-.05f);
            return false;
        }
        if (current>=1) return true;
        current=Math.min(1,current+Math.max(.25f,current)*.25f);
        return false;
    }

    float visible(float partial) {
        float value=previous+(current-previous)*Math.clamp(partial,0f,1f);
        // Fill slightly early so the user sees a complete bar before the page replaces it.
        return Math.min(1f,value*8f/7f);
    }
}
