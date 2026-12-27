package com.android.keyguard;

import android.content.Context;
import android.widget.FrameLayout;

/** Imitación: el teclado del PIN y el de la SIM. */
public class KeyguardPinBasedInputView extends FrameLayout {
    public PasswordTextView mPasswordEntry;

    public KeyguardPinBasedInputView(Context context) {
        super(context);
    }
}
