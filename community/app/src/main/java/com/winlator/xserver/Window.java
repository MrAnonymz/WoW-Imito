package com.winlator.xserver;

import android.util.ArrayMap;
import android.util.SparseArray;

import com.winlator.core.Bitmask;
import com.winlator.renderer.FullscreenTransformation;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.PropertyNotify;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Stack;

public class Window extends XResource {
    public static final int FLAG_X = 1<<0;
    public static final int FLAG_Y = 1<<1;
    public static final int FLAG_WIDTH = 1<<2;
    public static final int FLAG_HEIGHT = 1<<3;
    public static final int FLAG_BORDER_WIDTH = 1<<4;
    public static final int FLAG_SIBLING = 1<<5;
    public static final int FLAG_STACK_MODE = 1<<6;
    public enum StackMode {ABOVE, BELOW, TOP_IF, BOTTOM_IF, OPPOSITE}
    public enum MapState {UNMAPPED, UNVIEWABLE, VIEWABLE}
    public enum WMHints {FLAGS, INPUT, INITIAL_STATE, ICON_PIXMAP, ICON_WINDOW, ICON_X, ICON_Y, ICON_MASK, WINDOW_GROUP}
    public enum Type {NORMAL, DIALOG}
    private Drawable content;
    private short x;
    private short y;
    private short width;
    private short height;
    private short borderWidth;
    private long geometryRevision;
    private ArrayMap<String, Object> tags;
    private Window parent;
    public final XClient originClient;
    public final WindowAttributes attributes = new WindowAttributes(this);
    private final SparseArray<Property> properties = new SparseArray<>();
    private final ArrayList<Window> children = new ArrayList<>();
    private final List<Window> immutableChildren = Collections.unmodifiableList(children);
    private final ArrayList<EventListener> eventListeners = new ArrayList<>();
    private FullscreenTransformation fullscreenTransformation;

    public Window(int id, Drawable content, int x, int y, int width, int height, XClient originClient) {
        super(id);
        this.content = content;
        this.x = (short)x;
        this.y = (short)y;
        this.width = (short)width;
        this.height = (short)height;
        this.originClient = originClient;
    }

    public short getX() {
        return x;
    }

    public void setX(short x) {
        if (this.x != x) geometryRevision++;
        this.x = x;
    }

    public short getY() {
        return y;
    }

    public void setY(short y) {
        if (this.y != y) geometryRevision++;
        this.y = y;
    }

    public short getWidth() {
        return width;
    }

    public void setWidth(short width) {
        if (this.width != width) geometryRevision++;
        this.width = width;
    }

    public short getHeight() {
        return height;
    }

    public void setHeight(short height) {
        if (this.height != height) geometryRevision++;
        this.height = height;
    }

    public short getBorderWidth() {
        return borderWidth;
    }

    public void setBorderWidth(short borderWidth) {
        if (this.borderWidth != borderWidth) geometryRevision++;
        this.borderWidth = borderWidth;
    }

    public long getGeometryRevision() {
        return geometryRevision;
    }

    public void setTag(Object value) {
        setTag("tag", value);
    }

    public Object getTag() {
        return getTag("tag");
    }

    public void setTag(String key, Object value) {
        (tags == null ? (tags = new ArrayMap<>()) : tags).put(key, value);
    }

    public Object getTag(String key) {
        return getTag(key, null);
    }

    public Object getTag(String key, Object fallback) {
        return (tags == null ? (tags = new ArrayMap<>()) : tags).getOrDefault(key, fallback);
    }

    public void removeTag(String key) {
        if (tags != null) tags.remove(key);
    }

    public Drawable getContent() {
        return content;
    }

    public synchronized void setContent(Drawable content) {
        if (this.content != content) {
            geometryRevision++;
            nativeFramePresented = false;
            newNativeSurface = false;
        }
        this.content = content;
    }

    public Window getParent() {
        return parent;
    }

    public Property getProperty(int id) {
        return properties.get(id);
    }

    public void addProperty(Property property) {
        properties.put(property.name, property);
    }

    public void removeProperty(int id) {
        properties.remove(id);
        sendEvent(Event.PROPERTY_CHANGE, new PropertyNotify(this, id, true));
    }

    public Property modifyProperty(int atom, int type, Property.Format format, Property.Mode mode, byte[] data) {
        Property property = getProperty(atom);
        boolean modified = false;
        if (property == null) {
            addProperty((property = new Property(atom, type, format, data)));
            modified = true;
        }
        else if (mode == Property.Mode.REPLACE) {
            if (property.format == format) {
                property.replace(data);
            }
            else properties.put(atom, new Property(atom, type, format, data));
            modified = true;
        }
        else if (property.format == format && property.type == type) {
            if (mode == Property.Mode.PREPEND) {
                property.prepend(data);
            }
            else if (mode == Property.Mode.APPEND) {
                property.append(data);
            }
            modified = true;
        }

        if (modified) {
            sendEvent(Event.PROPERTY_CHANGE, new PropertyNotify(this, atom, false));
            return property;
        }
        else return null;
    }

    public String getName() {
        Property property = getProperty(Atom.WM_NAME);
        return property != null ? property.toString() : "";
    }

    public String getClassName() {
        Property property = getProperty(Atom.WM_CLASS);
        return property != null ? property.toString() : "";
    }

    public int getWMHintsValue(WMHints wmHints) {
        Property property = getProperty(Atom.WM_HINTS);
        return property != null ? property.getInt(wmHints.ordinal()) : 0;
    }

    public int getProcessId() {
        Property property = getProperty(Atom._NET_WM_PID);
        return property != null ? property.getInt(0) : 0;
    }

    public int getTransientFor() {
        Property property = getProperty(Atom.WM_TRANSIENT_FOR);
        return property != null ? property.getInt(0) : 0;
    }

    public boolean isWoW64() {
        Property property = getProperty(Atom._NET_WM_WOW64);
        return property != null && property.data.get(0) == 1;
    }

    // Set by the compositor only for an unpainted, covering leaf swapchain.
    // The X11 mapping and events stay intact. Pointer targeting follows the
    // scene until the next GL scene update admits this window.
    private volatile boolean waitingForFirstPaint;

    public void setWaitingForFirstPaint(boolean waiting) {
        waitingForFirstPaint = waiting;
    }

    private volatile boolean nativeFramePresented;
    private volatile boolean newNativeSurface;

    /** Only set after a completed native Present copy, never just on window mapping. */
    public synchronized boolean markNativeFramePresented(Drawable frame) {
        if (frame != content) return false;
        if (!nativeFramePresented) {
            newNativeSurface = true;
            nativeFramePresented = true;
        }
        return true;
    }

    public boolean hasPresentedFrame() {
        return nativeFramePresented;
    }

    public boolean takeNewNativeSurface() {
        if (!newNativeSurface) return false;
        synchronized (this) {
            boolean first = newNativeSurface;
            newNativeSurface = false;
            return first;
        }
    }

    public boolean isSurface() {
        if (nativeFramePresented) return true;
        Property property = getProperty(Atom._NET_WM_SURFACE);
        return property != null && property.data.get(0) == 1;
    }

    public boolean isDesktopWindow() {
        return getClassName().equals("explorer.exe");
    }

    public boolean isDialogBox() {
        return getType() == Type.DIALOG && getTransientFor() > 0 && hasDecoration(Decoration.TITLE) && !(hasDecoration(Decoration.MINIMIZE) && hasDecoration(Decoration.MAXIMIZE));
    }

    public Bitmask getDecorations() {
        Property property = getProperty(Atom._MOTIF_WM_HINTS);
        return new Bitmask(property != null ? property.getInt(2) : 0);
    }

    public boolean hasNoDecorations() {
        return getDecorations().isEmpty();
    }

    public boolean hasDecoration(Decoration decoration) {
        return getDecorations().isSet(decoration.flag());
    }

    public Type getType() {
        Property property = getProperty(Atom._NET_WM_WINDOW_TYPE);
        return property != null && property.toString().equals("_NET_WM_WINDOW_TYPE_DIALOG") ? Type.DIALOG : Type.NORMAL;
    }

    public long getHandle() {
        Property property = getProperty(Atom._NET_WM_HWND);
        if (property == null || property.type != Atom.CARDINAL ||
                property.format != Property.Format.INT_ARRAY || property.data == null) return 0;
        int bytes = property.data.limit();
        if (bytes != 4 && bytes != 8) return 0;
        // Windows HWNDs have 32 significant bits, including for 64-bit callers.
        // Some Wine producers append an unrelated CARDINAL; never treat it as
        // handle bits. Zero-extension also preserves the bridge's handle > 0 test.
        return Integer.toUnsignedLong(property.getInt(0));
    }

    public boolean isApplicationWindow() {
        int windowGroup = getWMHintsValue(WMHints.WINDOW_GROUP);
        return isRenderable() && !getName().isEmpty() && windowGroup == id;
    }

    public boolean isInputOutput() {
        return content != null;
    }

    public void addChild(Window child) {
        if (child == null || child.parent == this) return;
        child.parent = this;
        child.geometryRevision++;
        children.add(child);
    }

    public void removeChild(Window child) {
        if (child == null || child.parent != this) return;
        child.parent = null;
        child.geometryRevision++;
        children.remove(child);
    }

    public Window previousSibling() {
        if (parent == null) return null;
        int index = parent.children.indexOf(this);
        return index > 0 ? parent.children.get(index-1) : null;
    }

    public Window nextSibling() {
        if (parent == null) return null;
        int index = parent.children.indexOf(this);
        return index >= 0 && (index+1) < parent.children.size() ? parent.children.get(index+1) : null;
    }

    public void moveChildAbove(Window child, Window sibling) {
        children.remove(child);
        if (sibling != null && children.contains(sibling)) {
            children.add(children.indexOf(sibling) + 1, child);
        }
        else children.add(child);
    }

    public void moveChildBelow(Window child, Window sibling) {
        children.remove(child);
        if (sibling != null && children.contains(sibling)) {
            children.add(children.indexOf(sibling), child);
        }
        else children.add(0, child);
    }

    public List<Window> getChildren() {
        return immutableChildren;
    }

    public int getChildCount() {
        return children.size();
    }

    public void addEventListener(EventListener eventListener) {
        eventListeners.add(eventListener);
    }

    public void removeEventListener(EventListener eventListener) {
        eventListeners.remove(eventListener);
    }

    public boolean hasEventListenerFor(int eventId) {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(eventId)) return true;
        }
        return false;
    }

    public boolean hasEventListenerFor(Bitmask mask) {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(mask)) return true;
        }
        return false;
    }

    public boolean hasEventListenerFor(Bitmask mask, XClient client) {
        for (EventListener listener : eventListeners)
            if (listener.client == client && listener.isInterestedIn(mask)) return true;
        return false;
    }

    public void sendEvent(int eventId, Event event) {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(eventId)) {
                eventListener.sendEvent(event);
            }
        }
    }

    public void sendEvent(Bitmask eventMask, Event event) {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(eventMask)) {
                eventListener.sendEvent(event);
            }
        }
    }

    public void sendEvent(int eventId, Event event, XClient client) {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(eventId) && eventListener.client == client) {
                eventListener.sendEvent(event);
            }
        }
    }

    public void sendEvent(Bitmask eventMask, Event event, XClient client) {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(eventMask) && eventListener.client == client) {
                eventListener.sendEvent(event);
            }
        }
    }

    public void sendEvent(Event event) {
        for (EventListener eventListener : eventListeners) eventListener.sendEvent(event);
    }

    public boolean isRenderable() {
        return attributes.isMapped() && width > 1 && height > 1;
    }

    public Window getSceneWindow() {
        if (!isRenderable()) return null;
        Window displayed = this;
        for (Window owner = parent; owner != null; owner = owner.parent) {
            if (!owner.isRenderable()) return null;
            if (!owner.attributes.isRenderSubwindows()) {
                // Automatic XComposite can draw a child through its parent's texture.
                Drawable drawable = owner.getContent();
                if (drawable == null || !drawable.hasTextureSource(displayed)) return null;
                displayed = owner;
            }
        }
        Drawable drawable = displayed.getContent();
        return displayed.parent != null && displayed.attributes.isViewable() &&
                drawable != null && !drawable.isOffscreenStorage() ? displayed : null;
    }

    public boolean containsPoint(short rootX, short rootY) {
        return containsPoint(rootX, rootY, false);
    }

    public boolean containsPoint(short rootX, short rootY, boolean useFullscreenTransformation) {
        short[] localPoint = rootPointToLocal(rootX, rootY, useFullscreenTransformation);
        short width = fullscreenTransformation != null && useFullscreenTransformation ? fullscreenTransformation.width : this.width;
        short height = fullscreenTransformation != null && useFullscreenTransformation ? fullscreenTransformation.height : this.height;
        return localPoint[0] >= 0 && localPoint[1] >= 0 && localPoint[0] <= width && localPoint[1] <= height;
    }

    public short[] rootPointToLocal(short x, short y) {
        return rootPointToLocal(x, y, false);
    }

    public short[] rootPointToLocal(short x, short y, boolean useFullscreenTransformation) {
        Window window = this;
        while (window != null) {
            x -= window.fullscreenTransformation != null && useFullscreenTransformation ? window.fullscreenTransformation.x : window.x;
            y -= window.fullscreenTransformation != null && useFullscreenTransformation ? window.fullscreenTransformation.y : window.y;
            window = window.parent;
        }
        return new short[]{x, y};
    }

    public short[] localPointToRoot(short x, short y) {
        return localPointToRoot(x, y, false);
    }

    public short[] localPointToRoot(short x, short y, boolean useFullscreenTransformation) {
        Window window = this;
        while (window != null) {
            x += window.fullscreenTransformation != null && useFullscreenTransformation ? window.fullscreenTransformation.x : window.x;
            y += window.fullscreenTransformation != null && useFullscreenTransformation ? window.fullscreenTransformation.y : window.y;
            window = window.parent;
        }
        return new short[]{x, y};
    }

    public short getRootX() {
        return getRootX(false);
    }

    public short getRootX(boolean useFullscreenTransformation) {
        short rootX = fullscreenTransformation != null && useFullscreenTransformation ? fullscreenTransformation.x : x;
        Window window = parent;
        while (window != null) {
            rootX += window.fullscreenTransformation != null && useFullscreenTransformation ? window.fullscreenTransformation.x : window.x;
            window = window.parent;
        }
        return rootX;
    }

    public short getRootY() {
        return getRootY(false);
    }

    public short getRootY(boolean useFullscreenTransformation) {
        short rootY = fullscreenTransformation != null && useFullscreenTransformation ? fullscreenTransformation.y : y;
        Window window = parent;
        while (window != null) {
            rootY += window.fullscreenTransformation != null && useFullscreenTransformation ? window.fullscreenTransformation.y : window.y;
            window = window.parent;
        }
        return rootY;
    }

    public Window getAncestorWithEventMask(Bitmask eventMask) {
        Window window = this;
        while (window != null) {
            if (window.hasEventListenerFor(eventMask)) return window;
            if (window.attributes.getDoNotPropagateMask().intersects(eventMask)) return null;
            window = window.parent;
        }
        return null;
    }

    /** Normal pointer delivery for the owner of an active XGrabPointer only. */
    public Window getAncestorWithEventMask(Bitmask eventMask, XClient client) {
        Window normal = getAncestorWithEventMask(eventMask);
        return normal != null && normal.hasEventListenerFor(eventMask, client) ? normal : null;
    }

    public Window getAncestorWithEventId(int eventId) {
        return getAncestorWithEventId(eventId, null);
    }

    public Window getAncestorWithEventId(int eventId, Window endWindow) {
        Window window = this;
        while (window != null) {
            if (window.hasEventListenerFor(eventId)) return window;
            if (window == endWindow || window.attributes.getDoNotPropagateMask().isSet(eventId)) return null;
            window = window.parent;
        }
        return null;
    }

    public boolean isAncestorOf(Window window) {
        if (window == this) return false;
        while (window != null) {
            if (window == this) return true;
            window = window.parent;
        }
        return false;
    }

    public Window getChildByCoords(short x, short y) {
        return getChildByCoords(x, y, false);
    }

    public Window getChildByCoords(short x, short y, boolean useFullscreenTransformation) {
        for (int i = children.size()-1; i >= 0; i--) {
            Window child = children.get(i);
            if (!child.waitingForFirstPaint && child.attributes.isMapped() && child.containsPoint(x, y, useFullscreenTransformation)) return child;
        }
        return null;
    }

    public MapState getMapState() {
        if (!attributes.isMapped()) return MapState.UNMAPPED;
        Window window = this;
        do {
            window = window.parent;
            if (window == null) return MapState.VIEWABLE;
        }
        while (window.attributes.isMapped());
        return MapState.UNVIEWABLE;
    }

    public Bitmask getAllEventMasks() {
        Bitmask eventMask = new Bitmask();
        for (EventListener eventListener : eventListeners) eventMask.join(eventListener.eventMask);
        return eventMask;
    }

    public EventListener getButtonPressListener() {
        for (EventListener eventListener : eventListeners) {
            if (eventListener.isInterestedIn(Event.BUTTON_PRESS)) return eventListener;
        }
        return null;
    }

    public void disableAllDescendants() {
        Stack<Window> stack = new Stack<>();
        stack.push(this);
        while (!stack.isEmpty()) {
            Window window = stack.pop();
            window.attributes.setEnabled(false);
            stack.addAll(window.children);
        }
    }

    public String stringifyProperties() {
        String result = "";
        for (int i = 0; i < properties.size(); i++) {
            Property property = properties.valueAt(i);
            result += property.nameAsString()+"="+property+"\n";
        }
        return result;
    }

    public FullscreenTransformation getFullscreenTransformation() {
        return fullscreenTransformation;
    }

    public void setFullscreenTransformation(FullscreenTransformation fullscreenTransformation) {
        this.fullscreenTransformation = fullscreenTransformation;
    }

    public boolean isIconic() {
        final int iconicState = 3;
        return getWMHintsValue(WMHints.INITIAL_STATE) == iconicState || height <= 32;
    }

    public boolean isLayered() {
        final int WindowLayeredHint = 1<<16;
        return (getWMHintsValue(WMHints.FLAGS) & WindowLayeredHint) != 0;
    }
}
