package com.smartcart.app.ui.auth

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.text.BidiFormatter
import androidx.core.text.TextDirectionHeuristicsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.smartcart.app.R
import com.smartcart.app.data.AppException
import com.smartcart.app.data.ErrorCode
import com.smartcart.app.viewmodel.auth.VerifyEmailState
import com.smartcart.app.viewmodel.auth.VerifyEmailViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** מסך 02 · אימות מייל. מצייר את עצמו לפי ה-state של ה-ViewModel, וסופר לאחור עד לשליחה חוזרת. */
class VerifyEmailFragment : Fragment(R.layout.fragment_verify_email) {
    private val viewModel: VerifyEmailViewModel by viewModels()

    /** true אחרי לחיצה על "שלחי שוב", עד שהקישור נשלח ומוצגת הודעה. */
    private var resending = false

    /** מחברת את הכפתורים ל-ViewModel, ומתחילה להאזין למצב ולספור לאחור. */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.auth_header_back).setOnClickListener { findNavController().popBackStack() }
        view.findViewById<View>(R.id.auth_submit).setOnClickListener { viewModel.onContinue() }
        view.findViewById<View>(R.id.auth_resend).setOnClickListener {
            if (viewModel.secondsUntilResend() == 0) {
                resending = true
                viewModel.onResend()
            }
        }
        view.findViewById<View>(R.id.auth_alternate).setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.auth_verify_confirm)
                .setNegativeButton(R.string.sc_cancel, null)
                .setPositiveButton(R.string.auth_verify_confirm_delete) { _, _ -> viewModel.onWrongEmail() }
                .show()
        }
        viewModel.state.observe(viewLifecycleOwner) { state -> render(view, state) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    renderCountdown(view)
                    delay(500)
                }
            }
        }
    }

    /** מציירת את המסך לפי המצב: הכתובת, "עוד לא אומת", שגיאות והמעבר לבית או להרשמה. */
    private fun render(view: View, state: VerifyEmailState) {
        val email = view.findViewById<TextView>(R.id.auth_verify_email)
        if (state.notVerifiedYet) {
            view.findViewById<View>(R.id.auth_verify_icon).isVisible = false
            view.findViewById<TextView>(R.id.auth_verify_heading).setText(R.string.auth_verify_pending)
            email.setText(R.string.auth_verify_pending_detail)
        } else {
            // הכתובת באנגלית בתוך משפט בעברית: עוטפים אותה כדי שהסדר לא יתהפך
            val masked = BidiFormatter.getInstance(true)
                .unicodeWrap(state.maskedEmail, TextDirectionHeuristicsCompat.LTR)
            email.text = getString(R.string.auth_verify_masked, masked)
        }
        view.findViewById<View>(R.id.auth_submit).isEnabled = !state.loading
        view.findViewById<View>(R.id.auth_alternate).isEnabled = !state.loading
        renderCountdown(view)

        if (!state.loading) {
            when (val code = state.error) {
                null -> if (resending) Snackbar.make(view, R.string.auth_verify_sent, Snackbar.LENGTH_LONG).show()
                // לחצה "מייל שגוי", אבל בינתיים הכתובת אומתה: ממשיכים כמו "אימתתי, המשך"
                ErrorCode.ALREADY_VERIFIED -> view.post { viewModel.onContinue() }
                else -> Snackbar.make(view, AppException(code).authErrorMessage(), Snackbar.LENGTH_LONG).show()
            }
            resending = false
        }
        if (state.verified || state.backToSignUp) {
            viewModel.onNavigated()
            findNavController().navigate(
                if (state.verified) R.id.action_verifyEmail_to_home else R.id.action_verifyEmail_to_createAccount,
            )
        }
    }

    /** "שלחי שוב": בזמן ההמתנה מוצגות השניות שנשארו והכפתור מושבת. */
    private fun renderCountdown(view: View) {
        val resend = view.findViewById<TextView>(R.id.auth_resend)
        val seconds = viewModel.secondsUntilResend()
        resend.isEnabled = seconds == 0 && viewModel.state.value?.loading != true
        resend.text = if (seconds > 0) {
            getString(R.string.auth_verify_countdown, "00:" + seconds.toString().padStart(2, '0'))
        } else {
            getString(R.string.auth_verify_resend)
        }
    }
}
