package com.alma.almaedit.edit;

import com.alma.almaedit.selection.Selection;

public interface BlockAccess<S> {
    boolean isAccessible(Selection.Point point);

    S getState(Selection.Point point);

    boolean isSupportedSource(Selection.Point point, S state);

    boolean setState(Selection.Point point, S state);
}
