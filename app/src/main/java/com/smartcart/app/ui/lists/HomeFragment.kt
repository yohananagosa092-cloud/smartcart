package com.smartcart.app.ui.lists

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.smartcart.app.R
import com.smartcart.app.viewmodel.lists.HomeState
import com.smartcart.app.viewmodel.lists.HomeViewModel
import kotlinx.coroutines.launch

/** מסך 06 · בית. מצייר את עצמו לפי ה-state של ה-ViewModel. */
class HomeFragment : Fragment(R.layout.fragment_home) {
    private val model: HomeViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val services = com.smartcart.app.data.ServiceLocator
        services.authRepository.currentUser()?.takeIf { it.isEmailVerified }?.let { user ->
            viewLifecycleOwner.lifecycleScope.launch {
                services.userRepository.ensureProfile(user.displayName, user.email).onSuccess {
                    if (model.state.value?.displayName.isNullOrEmpty()) model.load()
                    val intent = requireActivity().intent
                    val token = com.smartcart.app.ui.sharing.invitationToken(intent.data)
                    if (token != null && findNavController().currentDestination?.id == R.id.homeFragment) {
                        intent.data = null
                        findNavController().navigate(R.id.joinListFragment, bundleOf("token" to token))
                    }
                }.onFailure {
                    com.google.android.material.snackbar.Snackbar.make(view, R.string.sc_list_network_error,
                        com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show()
                }
            }
        }
        fun navigate(action: Int) = findNavController().navigate(action)
        view.findViewById<View>(R.id.btn_to_new_list).setOnClickListener { navigate(R.id.action_home_to_newList) }
        listOf(R.id.home_all_lists, R.id.btn_to_my_lists).forEach {
            view.findViewById<View>(it).setOnClickListener { navigate(R.id.action_home_to_myLists) }
        }
        view.findViewById<View>(R.id.btn_to_shared_lists).setOnClickListener { navigate(R.id.action_home_to_sharedLists) }
        listOf(R.id.btn_to_profile, R.id.home_avatar).forEach {
            view.findViewById<View>(it).setOnClickListener { navigate(R.id.action_home_to_profile) }
        }
        view.findViewById<View>(R.id.home_counts).setOnClickListener { navigate(R.id.action_home_to_myLists) }

        val invitationCard = view.findViewById<View>(R.id.home_invitation)
        viewLifecycleOwner.lifecycleScope.launch {
            val invitation = services.sharingRepository.pendingInvitations().getOrNull()?.firstOrNull() ?: return@launch
            view.findViewById<TextView>(R.id.home_invitation_title).text =
                getString(R.string.invitation_from, invitation.ownerName)
            view.findViewById<TextView>(R.id.home_invitation_detail).text =
                getString(R.string.invitation_list, invitation.listName)
            invitationCard.isVisible = true
            invitationCard.setOnClickListener {
                findNavController().navigate(R.id.action_home_to_invitation, bundleOf("token" to invitation.token))
            }
        }

        model.state.observe(viewLifecycleOwner) { state -> render(view, state) }
    }

    /** בכל פעם שהמסך מוצג טוענים מחדש, כדי שהמונים יתעדכנו אחרי יצירה, שיתוף או מחיקה של רשימה. */
    override fun onResume() {
        super.onResume()
        model.load()
    }

    /** מציירת את המסך לפי המצב: הברכה, המונים והרשימה האחרונה. */
    private fun render(view: View, state: HomeState) {
        view.findViewById<TextView>(R.id.home_greeting).apply {
            if (state.displayName.isNotEmpty()) text = getString(R.string.sc_hello, state.displayName)
            isVisible = state.displayName.isNotEmpty()
        }
        view.findViewById<TextView>(R.id.home_avatar).apply {
            text = state.initials
            isVisible = state.initials.isNotEmpty()
        }
        val recent = view.findViewById<View>(R.id.btn_to_list_editor)
        val title = view.findViewById<TextView>(R.id.home_recent_name)
        val detail = view.findViewById<TextView>(R.id.home_recent_detail)
        val latest = state.latestList
        recent.isEnabled = latest != null
        if (latest != null) {
            title.text = latest.name
            val parts = mutableListOf(getString(R.string.sc_home_items, latest.itemCount))
            if (latest.cheapestChain != null && latest.cheapestTotal != null) {
                parts.add(getString(R.string.sc_home_price, latest.cheapestChain.displayName, latest.cheapestTotal))
            }
            detail.text = parts.joinToString(" · ")
            recent.setOnClickListener {
                findNavController().navigate(R.id.action_home_to_listEditor, bundleOf("listId" to latest.id))
            }
        } else {
            detail.text = ""
            title.setText(
                when {
                    state.loading -> R.string.list_loading
                    state.error != null -> R.string.sc_lists_loading_error
                    else -> R.string.list_none
                },
            )
        }
        if (state.loading && latest == null) return // עוד אין מספרים להציג
        view.findViewById<TextView>(R.id.home_created).text = state.createdCount.toString()
        view.findViewById<TextView>(R.id.home_shared).text = state.sharedCount.toString()
        view.findViewById<TextView>(R.id.home_private).text = state.privateCount.toString()
    }
}
