package com.android.settings.security;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.UserHandle;
import android.text.Html;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.android.internal.widget.LockPatternUtils;
import com.android.internal.widget.LockscreenCredential;
import com.android.settings.R;
import com.android.settings.password.ChooseLockGeneric;
import com.android.settings.password.ChooseLockSettingsHelper;
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity;
import com.android.settingslib.widget.FooterPreference;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.android.settingslib.widget.TopIntroPreference;

import static com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PASSWORD;
import static com.android.internal.widget.LockPatternUtils.CREDENTIAL_TYPE_PIN;

public class DuressPasswordMainActivity extends CollapsingToolbarBaseActivity {
    private static final String TAG = DuressPasswordMainActivity.class.getSimpleName();

    private static final int REQUEST_CONFIRM_CREDENTIAL = 100;
    private static final int REQUEST_CHOOSE_LOCK = 101;
    private static final String KEY_HAS_ASKED_FOR_USER_CREDENTIALS = "asked_for_user_creds";

    @Nullable
    private LockscreenCredential userCredential;
    private boolean askedForUserCredentials;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setTitle(R.string.duress_pwd_pref_title);

        if (savedInstanceState != null) {
            userCredential = savedInstanceState.getParcelable(
                    ChooseLockSettingsHelper.EXTRA_KEY_PASSWORD, LockscreenCredential.class);
            askedForUserCredentials = savedInstanceState.getBoolean(KEY_HAS_ASKED_FOR_USER_CREDENTIALS);
        }

        if (userCredential != null) {
            attachFragmentIfNeeded();
            return;
        }

        if (!askedForUserCredentials) {
            var lockPatternUtils = new LockPatternUtils(this);
            int credType = lockPatternUtils.getCredentialTypeForUser(UserHandle.myUserId());
            if (credType != CREDENTIAL_TYPE_PIN && credType != CREDENTIAL_TYPE_PASSWORD) {
                askedForUserCredentials = true;
                var intent = new Intent(this, ChooseLockGeneric.class);
                startActivityForResult(intent, REQUEST_CHOOSE_LOCK);
                return;
            }

            launchConfirmCredential();
        }
    }

    private void launchConfirmCredential() {
        askedForUserCredentials = true;
        boolean launched = new ChooseLockSettingsHelper.Builder(this)
                .setRequestCode(REQUEST_CONFIRM_CREDENTIAL)
                .setReturnCredentials(true)
                .show();
        if (!launched) {
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(ChooseLockSettingsHelper.EXTRA_KEY_PASSWORD, userCredential);
        outState.putBoolean(KEY_HAS_ASKED_FOR_USER_CREDENTIALS, askedForUserCredentials);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CHOOSE_LOCK) {
            var lockPatternUtils = new LockPatternUtils(this);
            int credType = lockPatternUtils.getCredentialTypeForUser(UserHandle.myUserId());
            if (credType == CREDENTIAL_TYPE_PIN || credType == CREDENTIAL_TYPE_PASSWORD) {
                launchConfirmCredential();
            } else {
                finish();
            }
            return;
        }
        if (requestCode == REQUEST_CONFIRM_CREDENTIAL) {
            if (resultCode == RESULT_OK && data != null) {
                userCredential = data.getParcelableExtra(
                        ChooseLockSettingsHelper.EXTRA_KEY_PASSWORD, LockscreenCredential.class);
                if (userCredential != null) {
                    attachFragmentIfNeeded();
                    return;
                }
            }
            finish();
        }
    }

    private void attachFragmentIfNeeded() {
        var fm = getSupportFragmentManager();
        if (fm.findFragmentById(com.android.settingslib.collapsingtoolbar.R.id.content_frame) == null) {
            fm.beginTransaction()
                    .replace(com.android.settingslib.collapsingtoolbar.R.id.content_frame,
                            new DuressPasswordFragment())
                    .commitNow();
        }
    }

    @Nullable
    LockscreenCredential getUserCredential() {
        return userCredential;
    }

    public static class DuressPasswordFragment extends SettingsBasePreferenceFragment {
        private static final int REQUEST_SETUP = 200;

        @Override
        public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
            var context = requireContext();
            PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
            setPreferenceScreen(screen);
            rebuildPreferences();
        }

        @Override
        public void onResume() {
            super.onResume();
            rebuildPreferences();
        }

        @Override
        public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
            super.onActivityResult(requestCode, resultCode, data);
            if (requestCode == REQUEST_SETUP && resultCode == RESULT_OK) {
                rebuildPreferences();
            }
        }

        private void rebuildPreferences() {
            var activity = (DuressPasswordMainActivity) requireActivity();
            LockscreenCredential ownerCred = activity.getUserCredential();
            if (ownerCred == null) {
                return;
            }

            PreferenceScreen screen = getPreferenceScreen();
            screen.removeAll();
            var context = requireContext();
            var lpu = new LockPatternUtils(context);

            var intro = new TopIntroPreference(context);
            intro.setTitle(R.string.duress_pwd_description);
            screen.addPreference(intro);

            int credType = lpu.getCredentialTypeForUser(UserHandle.myUserId());
            boolean isPin = credType == CREDENTIAL_TYPE_PIN;
            boolean isPassword = credType == CREDENTIAL_TYPE_PASSWORD;
            boolean isSupportedLockType = isPin || isPassword;
            boolean hasDuress = lpu.hasDuressCredentials(ownerCred);

            var category = new PreferenceCategory(context);
            screen.addPreference(category);

            var actionPref = new Preference(context);
            if (!isSupportedLockType) {
                actionPref.setTitle(R.string.duress_pwd_action_add);
                actionPref.setSummary(R.string.duress_pwd_requires_pin_or_password);
                actionPref.setEnabled(false);
            } else {
                if (hasDuress) {
                    actionPref.setTitle(isPin ? R.string.duress_pwd_action_update_pin
                            : R.string.duress_pwd_action_update_password);
                } else {
                    actionPref.setTitle(isPin ? R.string.duress_pwd_action_add_pin
                            : R.string.duress_pwd_action_add_password);
                }
                actionPref.setOnPreferenceClickListener(p -> {
                    launchSetup(isPin, hasDuress, ownerCred);
                    return true;
                });
            }
            category.addPreference(actionPref);

            if (hasDuress) {
                var deletePref = new Preference(context);
                deletePref.setTitle(isPin ? R.string.duress_pwd_action_delete_pin
                        : isPassword ? R.string.duress_pwd_action_delete_password
                        : R.string.duress_pwd_action_delete);
                deletePref.setOnPreferenceClickListener(p -> {
                    showDeleteDialog(lpu, ownerCred, isPin);
                    return true;
                });
                category.addPreference(deletePref);
            }

            var footer = new FooterPreference(context);
            footer.setTitle(Html.fromHtml(getString(R.string.duress_pwd_save_warning_text),
                    Html.FROM_HTML_MODE_COMPACT));
            screen.addPreference(footer);
        }

        private void launchSetup(boolean isPin, boolean isUpdate, LockscreenCredential ownerCred) {
            var intent = new Intent(requireContext(), DuressPasswordSetupActivity.class);
            intent.putExtra(DuressPasswordSetupActivity.EXTRA_IS_PIN, isPin);
            intent.putExtra(DuressPasswordSetupActivity.EXTRA_IS_UPDATE, isUpdate);
            intent.putExtra(DuressPasswordSetupActivity.EXTRA_USER_CREDENTIAL, ownerCred);
            startActivityForResult(intent, REQUEST_SETUP);
        }

        private void showDeleteDialog(LockPatternUtils lpu, LockscreenCredential ownerCred, boolean isPin) {
            var d = new AlertDialog.Builder(requireContext());
            d.setMessage(R.string.duress_pwd_action_delete_confirmation);
            d.setNegativeButton(R.string.duress_pwd_cancel_button, null);
            d.setPositiveButton(R.string.duress_pwd_delete_button, (dialog, which) -> {
                try {
                    lpu.deleteDuressCredentials(ownerCred);
                } catch (Throwable e) {
                    Log.e(TAG, "", e);
                    var err = new AlertDialog.Builder(requireContext());
                    err.setMessage(getString(R.string.duress_pwd_delete_error, e.toString()));
                    err.setNeutralButton(R.string.duress_pwd_error_dialog_dismiss, null);
                    err.show();
                    return;
                }
                Toast.makeText(requireContext(),
                        isPin ? R.string.duress_pwd_toast_deleted_pin : R.string.duress_pwd_toast_deleted_password,
                        Toast.LENGTH_SHORT).show();
                rebuildPreferences();
            });
            d.show();
        }
    }
}
