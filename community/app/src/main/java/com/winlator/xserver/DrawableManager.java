package com.winlator.xserver;

import android.util.SparseArray;

import com.winlator.core.Callback;
import com.winlator.renderer.Texture;

public class DrawableManager extends XResourceManager implements XResourceManager.OnResourceLifecycleListener {
    private final XServer xServer;
    private final SparseArray<Drawable> drawables = new SparseArray<>();

    public DrawableManager(XServer xServer) {
        this.xServer = xServer;
        xServer.pixmapManager.addOnResourceLifecycleListener(this);
    }

    public Drawable getDrawable(int id) {
        return drawables.get(id);
    }

    public Drawable createDrawable(int id, short width, short height, byte depth) {
        return createDrawable(id, width, height, xServer.pixmapManager.getVisualForDepth(depth));
    }

    public Drawable createDrawable(int id, short width, short height, Visual visual) {
        return createDrawable(id, width, height, visual, true);
    }

    /** DRI3 supplies storage from the received hardware buffer or mapped file. */
    public Drawable createImportedDrawable(int id, short width, short height, Visual visual) {
        return createDrawable(id, width, height, visual, false);
    }

    private Drawable createDrawable(int id, short width, short height, Visual visual, boolean allocatePixels) {
        if (id != 0 && drawables.indexOfKey(id) >= 0) return null;
        Drawable drawable = new Drawable(id, width, height, visual, allocatePixels);
        if (id != 0) drawables.put(id, drawable);
        return drawable;
    }

    public void removeDrawable(int id) {
        Drawable drawable = drawables.get(id);

        if (drawable.getTexture() != null) {
            xServer.getRenderer().xServerView.queueEvent(() -> {
                synchronized (drawable.renderLock) {
                    // Queued frames can install their texture after the X resource was removed.
                    Texture texture = drawable.getTexture();
                    if (texture != null && texture.getOwner() == drawable) {
                        texture.setOwner(null);
                        texture.destroy();
                    }
                }
            });
        }

        Callback<Drawable> onDestroyListener = drawable.getOnDestroyListener();
        if (onDestroyListener != null) onDestroyListener.call(drawable);

        drawable.setOnDrawListener(null);
        drawables.remove(id);
    }

    @Override
    public void onFreeResource(XResource resource) {
        if (resource instanceof Pixmap) removeDrawable(((Pixmap)resource).drawable.id);
    }

    public Visual getVisual() {
        return xServer.pixmapManager.visual;
    }
}
