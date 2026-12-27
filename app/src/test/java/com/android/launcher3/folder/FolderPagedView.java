package com.android.launcher3.folder;

import android.content.Context;
import android.view.View;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.PagedView;

import de.robv.android.xposed.XposedBridge;

/** Imitación: lo de dentro de una abierta. */
public class FolderPagedView extends PagedView {
    private final Folder mFolder;

    FolderPagedView(Context context, Folder folder) {
        super(context);
        mFolder = folder;
    }

    public View createNewView(Object item) {
        return (View) XposedBridge.call(FolderPagedView.class, "createNewView", this,
                () -> new BubbleTextView(getContext()), item);
    }

    void bindItems(int count) {
        removeAllViews();
        CellLayout page = new CellLayout(getContext());
        addView(page);
        for (int i = 0; i < count; i++) page.addView(createNewView(null));
    }
}
