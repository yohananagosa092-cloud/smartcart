package com.smartcart.app.ui.auth

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputLayout
import com.smartcart.app.R
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.viewmodel.auth.CreateAccountState
import com.smartcart.app.viewmodel.auth.CreateAccountViewModel
import com.smartcart.app.viewmodel.auth.PasswordStrength

/** מסך 01 · הרשמה. שולח ל-ViewModel כל הקלדה, ומצייר את עצמו לפי ה-state שחוזר. */
class CreateAccountFragment : Fragment(R.layout.fragment_create_account) {
    private val viewModel: CreateAccountViewModel by viewModels()

    /** מחברת את השדות והכפתורים ל-ViewModel, ומתחילה להאזין למצב המסך. */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val name = view.findViewById<TextInputLayout>(R.id.auth_name_field)
        val email = view.findViewById<TextInputLayout>(R.id.auth_email_field)
        val password = view.findViewById<TextInputLayout>(R.id.auth_password_field)
        val terms = view.findViewById<MaterialCheckBox>(R.id.auth_terms_check)
        val termsMessage = view.findViewById<View>(R.id.auth_terms_validation)

        name.editText?.doAfterTextChanged { viewModel.onNameTyped(it.toString()) }
        email.editText?.doAfterTextChanged { viewModel.onEmailTyped(it.toString()) }
        password.editText?.doAfterTextChanged { viewModel.onPasswordTyped(it.toString()) }
        terms.setOnCheckedChangeListener { _, checked ->
            if (checked) termsMessage.isVisible = false
            viewModel.onTermsChecked(checked)
        }
        // הכפתור נשאר לחיץ גם בלי אישור התנאים, כדי להסביר מה חסר; ה-ViewModel לא שולח טופס לא תקין
        view.findViewById<View>(R.id.auth_submit).setOnClickListener {
            termsMessage.isVisible = !terms.isChecked
            viewModel.submit()
        }
        listOf(R.id.auth_header_back, R.id.auth_alternate).forEach { id ->
            view.findViewById<View>(id).setOnClickListener { findNavController().popBackStack() }
        }
        viewModel.state.observe(viewLifecycleOwner) { state -> render(view, state) }
    }

    /** מציירת את המסך לפי המצב: שגיאות מתחת לשדות, מד החוזק, הכפתור והמעבר למסך 02. */
    private fun render(view: View, state: CreateAccountState) {
        val failure = state.error?.let { AppException(it) }
        val failureText = failure?.let { getString(it.authErrorMessage()) }
        val email = view.findViewById<TextInputLayout>(R.id.auth_email_field)
        val password = view.findViewById<TextInputLayout>(R.id.auth_password_field)
        view.findViewById<TextInputLayout>(R.id.auth_name_field).error =
            if (state.nameError) getString(R.string.auth_invalid_name) else null
        email.error = when {
            state.emailError -> getString(R.string.auth_invalid_email)
            state.error == ErrorCode.EMAIL_IN_USE || state.error == ErrorCode.INVALID_EMAIL -> failureText
            else -> null
        }
        password.error = if (state.passwordError || state.error == ErrorCode.WEAK_PASSWORD) {
            getString(R.string.auth_short_password)
        } else {
            null
        }

        val strengthText = view.findViewById<TextView>(R.id.auth_strength_text)
        val typed = state.password.isNotEmpty()
        strengthText.isVisible = typed
        view.findViewById<LinearProgressIndicator>(R.id.auth_strength_bar).progress =
            if (typed) state.passwordStrength.ordinal + 1 else 0
        strengthText.setText(
            when (state.passwordStrength) {
                PasswordStrength.WEAK -> R.string.auth_strength_weak
                PasswordStrength.MEDIUM -> R.string.auth_strength_good
                PasswordStrength.STRONG -> R.string.auth_strength_strong
            },
        )
        view.findViewById<View>(R.id.auth_submit).isEnabled = !state.loading
        view.findViewById<View>(R.id.auth_alternate).isEnabled = !state.loading

        val shownOnField = state.error in listOf(
            ErrorCode.EMAIL_IN_USE, ErrorCode.INVALID_EMAIL, ErrorCode.WEAK_PASSWORD,
        )
        if (failureText != null && !shownOnField && !state.loading) {
            Snackbar.make(view, failureText, Snackbar.LENGTH_LONG).show()
        }
        if (state.signedUp) {
            viewModel.onNavigated()
            password.editText?.text?.clear()
            findNavController().navigate(R.id.action_createAccount_to_verifyEmail)
        }
    }
}
