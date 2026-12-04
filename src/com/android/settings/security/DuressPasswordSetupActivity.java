package com.android.settings.security;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.Html;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.android.internal.widget.LockPatternUtils;
import com.android.internal.widget.LockscreenCredential;
import com.android.internal.widget.PasswordValidationError;
import com.android.settings.R;
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.Objects;

public class DuressPasswordSetupActivity extends CollapsingToolbarBaseActivity {
    private static final String TAG = DuressPasswordSetupActivity.class.getSimpleName();

    public static final String EXTRA_IS_PIN = "is_pin";
    public static final String EXTRA_IS_UPDATE = "is_update";
    public static final String EXTRA_USER_CREDENTIAL = "user_credential";

    private boolean isPin;
    private boolean isUpdate;
    private LockscreenCredential userCredential;

    private TextView titleView;
    private TextInputLayout inputLayout;
    private TextInputEditText inputEditText;
    private MaterialButton primaryButton;

    private boolean isConfirmStep;
    @Nullable
    private String firstEntry;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setTitle("");

        var intent = getIntent();
        isPin = intent.getBooleanExtra(EXTRA_IS_PIN, true);
        isUpdate = intent.getBooleanExtra(EXTRA_IS_UPDATE, false);
        userCredential = Objects.requireNonNull(
                intent.getParcelableExtra(EXTRA_USER_CREDENTIAL, LockscreenCredential.class));

        setContentView(R.layout.duress_password_setup);

        titleView = requireViewById(R.id.setup_title);
        inputLayout = requireViewById(R.id.credential_input_layout);
        inputEditText = requireViewById(R.id.credential_input);
        primaryButton = requireViewById(R.id.primary_button);
        MaterialButton cancelButton = requireViewById(R.id.cancel_button);

        if (isPin) {
            inputEditText.setInputType(
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        } else {
            inputEditText.setInputType(
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }

        cancelButton.setOnClickListener(v -> {
            if (isConfirmStep) {
                enterFirstStep();
            } else {
                finish();
            }
        });
        primaryButton.setOnClickListener(v -> onPrimaryClicked());

        inputEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                updatePrimaryButtonState();
            }
        });

        inputEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                if (primaryButton.isEnabled()) {
                    onPrimaryClicked();
                }
                return true;
            }
            return false;
        });

        enterFirstStep();
        inputEditText.requestFocus();
    }

    private void enterFirstStep() {
        isConfirmStep = false;
        firstEntry = null;
        titleView.setText(isPin ? R.string.duress_pwd_enter_pin : R.string.duress_pwd_enter_password);
        inputLayout.setHint(isPin ? R.string.unlock_set_unlock_pin_title
                : R.string.unlock_set_unlock_password_title);
        inputLayout.setError(null);
        inputEditText.setText("");
        primaryButton.setText(R.string.next_label);
        updatePrimaryButtonState();
    }

    private void enterConfirmStep(String entry) {
        isConfirmStep = true;
        firstEntry = entry;
        titleView.setText(isPin ? R.string.duress_pwd_confirm_pin : R.string.duress_pwd_confirm_password);
        inputLayout.setHint(isPin ? R.string.unlock_set_unlock_pin_title
                : R.string.unlock_set_unlock_password_title);
        inputLayout.setError(null);
        inputEditText.setText("");
        primaryButton.setText(isUpdate ? R.string.duress_pwd_update_button
                : R.string.duress_pwd_add_button);
        updatePrimaryButtonState();
    }

    private LockscreenCredential createCandidateCredential(String text) {
        return isPin ? LockscreenCredential.createPin(text)
                : LockscreenCredential.createPassword(text);
    }

    private boolean matchesOwnerCredential(String text) {
        if (userCredential.isNone() || text.isEmpty()) {
            return false;
        }
        return userCredential.equals(createCandidateCredential(text));
    }

    private void updatePrimaryButtonState() {
        String text = inputEditText.getText() != null ? inputEditText.getText().toString() : "";

        if (!isConfirmStep && matchesOwnerCredential(text)) {
            inputLayout.setError(getString(isPin ? R.string.duress_pwd_same_as_owner_pin_error
                    : R.string.duress_pwd_same_as_owner_password_error));
            primaryButton.setEnabled(false);
            return;
        }

        inputLayout.setError(null);
        primaryButton.setEnabled(!text.isEmpty());
    }

    private void onPrimaryClicked() {
        String text = inputEditText.getText() != null ? inputEditText.getText().toString() : "";

        if (!isConfirmStep) {
            if (matchesOwnerCredential(text)) {
                inputLayout.setError(getString(isPin ? R.string.duress_pwd_same_as_owner_pin_error
                        : R.string.duress_pwd_same_as_owner_password_error));
                primaryButton.setEnabled(false);
                return;
            }

            LockscreenCredential candidate = createCandidateCredential(text);
            List<PasswordValidationError> errors = LockPatternUtils.validateDuressCredential(candidate);
            if (!errors.isEmpty()) {
                inputLayout.setError(convertValidationErrors(errors));
                return;
            }

            enterConfirmStep(text);
            return;
        }

        if (!text.equals(firstEntry)) {
            inputLayout.setError(getText(isPin ? R.string.duress_pwd_pin_mismatch_error
                    : R.string.duress_pwd_password_mismatch_error));
            return;
        }

        LockscreenCredential candidate = createCandidateCredential(text);
        LockscreenCredential pin = isPin ? candidate : LockscreenCredential.createNone();
        LockscreenCredential password = isPin ? LockscreenCredential.createNone() : candidate;
        var lpu = new LockPatternUtils(this);

        Runnable saveAction = () -> {
            try {
                lpu.setDuressCredentials(userCredential, pin, password);
            } catch (Throwable e) {
                Log.e(TAG, "", e);
                var d = new AlertDialog.Builder(this);
                d.setMessage(getString(R.string.duress_pwd_save_error, e.toString()));
                d.setNeutralButton(R.string.duress_pwd_error_dialog_dismiss, null);
                d.show();
                return;
            }
            int toastRes = isUpdate
                    ? (isPin ? R.string.duress_pwd_toast_updated_pin : R.string.duress_pwd_toast_updated_password)
                    : (isPin ? R.string.duress_pwd_toast_added_pin : R.string.duress_pwd_toast_added_password);
            Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        };

        var warning = new AlertDialog.Builder(this);
        warning.setTitle(R.string.duress_pwd_save_warning_title);
        warning.setMessage(Html.fromHtml(getString(R.string.duress_pwd_save_warning_text),
                Html.FROM_HTML_MODE_COMPACT));
        warning.setNegativeButton(R.string.duress_pwd_cancel_button, null);
        warning.setPositiveButton(R.string.duress_pwd_proceed_button, (d, which) -> saveAction.run());
        warning.show();
    }

    private String convertValidationErrors(List<PasswordValidationError> errors) {
        var sb = new StringBuilder();
        for (PasswordValidationError e : errors) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            switch (e.errorCode) {
                case PasswordValidationError.TOO_SHORT:
                    sb.append(getString(!isPin
                            ? R.string.lockpassword_password_too_short
                            : R.string.lockpassword_pin_too_short, e.requirement));
                    break;
                case PasswordValidationError.TOO_LONG:
                    sb.append(getString(!isPin
                            ? R.string.lockpassword_password_too_long
                            : R.string.lockpassword_pin_too_long, e.requirement + 1));
                    break;
                case PasswordValidationError.CONTAINS_INVALID_CHARACTERS:
                    sb.append(getString(R.string.lockpassword_illegal_character));
                    break;
                default:
                    sb.append(e.toString());
                    break;
            }
        }
        return sb.toString();
    }
}
