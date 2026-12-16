package com.smartcart.app.ui.lists

import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.smartcart.app.R

/** Restored legacy budget destinations use the comparison budget form. */
class BudgetFragment : Fragment() {
    override fun onResume() {
        super.onResume()
        val nav = findNavController()
        val args = Bundle(arguments ?: Bundle()).apply { putBoolean("budgetMode", true) }
        nav.popBackStack()
        nav.navigate(R.id.comparisonTypeFragment, args)
    }
}
