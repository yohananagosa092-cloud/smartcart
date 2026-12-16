package com.smartcart.app.ui.auth

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.google.android.material.textfield.TextInputLayout
import com.smartcart.app.R
import com.smartcart.app.data.AppException
import com.smartcart.app.viewmodel.auth.SignInDestination
import com.smartcart.app.viewmodel.auth.SignInState
import com.smartcart.app.viewmodel.auth.SignInViewModel

/** מסך 04 · התחברות. שולח ל-ViewModel כל הקלדה, ומצייר את עצמו לפי ה-state שחוזר. */
class SignInFragment : Fragment(R.layout.fragment_sign_in) {
    private val viewModel: SignInViewModel by viewModels()

    /** מחברת את השדות והכפתורים ל-ViewModel, ומתחילה להאזין למצב המסך. */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<TextInputLayout>(R.id.auth_email_field).editText
            ?.doAfterTextChanged { viewModel.onEmailTyped(it.toString()) }
        view.findViewById<TextInputLayout>(R.id.auth_password_field).editText
            ?.doAfterTextChanged { viewModel.onPasswordTyped(it.toString()) }
        view.findViewById<View>(R.id.auth_submit).setOnClickListener { viewModel.submit() }
        view.findViewById<View>(R.id.auth_alternate).setOnClickListener {
            findNavController().navigate(R.id.action_signIn_to_createAccount)
        }
        view.findViewById<View>(R.id.auth_forgot).setOnClickListener {
            findNavController().navigate(R.id.action_signIn_to_resetPassword)
        }
        viewModel.state.observe(viewLifecycleOwner) { state -> render(view, state) }
    }

    /** מציירת את המסך לפי המצב: שגיאות, מצב הכפתורים והמעבר לבית או לאימות המייל. */
    private fun render(view: View, state: SignInState) {
        view.findViewById<TextInputLayout>(R.id.auth_email_field).error =
            if (state.emailError) getString(R.string.auth_invalid_email) else null

        val failure = state.error?.let { AppException(it) }
        view.findViewById<View>(R.id.auth_sign_in_error_card).isVisible = failure != null
        if (failure != null) {
            view.findViewById<TextView>(R.id.auth_sign_in_error_text).setText(failure.authErrorMessage())
        }
        // כרטיס השגיאה מחליף את ברכת הפתיחה, כדי שהשדות יישארו במקום שרואים
        listOf(R.id.auth_sign_in_brand, R.id.auth_sign_in_welcome, R.id.auth_sign_in_introduction).forEach {
            view.findViewById<View>(it).isVisible = failure == null
        }

        view.findViewById<View>(R.id.auth_submit).isEnabled = state.canSubmit && !state.loading
        view.findViewById<View>(R.id.auth_alternate).isEnabled = !state.loading
        view.findViewById<View>(R.id.auth_forgot).isEnabled = !state.loading

        val destination = state.destination ?: return
        viewModel.onNavigated()
        view.findViewById<TextInputLayout>(R.id.auth_password_field).editText?.text?.clear()
        findNavController().navigate(
            when (destination) {
                SignInDestination.HOME -> R.id.action_signIn_to_home
                SignInDestination.VERIFY_EMAIL -> R.id.action_signIn_to_verifyEmail
            },
        )
    }
}
