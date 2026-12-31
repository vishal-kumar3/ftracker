package com.ftracker.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.updateLayoutParams
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import com.ftracker.mobile.feature.onboarding.FirstRunGate
import com.ftracker.mobile.feature.onboarding.FirstRunPreferences
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.applySystemBarInsets
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.databinding.ActivityMainBinding
import com.ftracker.mobile.feature.accounts.presentation.CardDetailFragment
import com.ftracker.mobile.feature.accounts.reminders.StatementDueScheduler
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val dockHiddenDestinations: Set<Int> =
        setOf(R.id.addFragment, R.id.firstRunFragment, R.id.teachParserFragment)

    val bottomNavigation: BottomNavigationView
        get() = binding.bottomNavigation

    override fun onCreate(savedInstanceState: Bundle?): Unit {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.navHostFragment.applySystemBarInsets(applyBottom = false)
        binding.bottomDock.applySystemBarInsets(applyTop = false)
        // The dock already pads for the gesture bar; Material would pad the pill a second time.
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavigation) { _, insets -> insets }
        val navHostFragment: NavHostFragment =
            supportFragmentManager.findFragmentById(binding.navHostFragment.id) as NavHostFragment
        val navController: NavController = navHostFragment.navController
        binding.bottomNavigation.setOnItemSelectedListener { menuItem ->
            HapticFeedbacks.performClick(binding.bottomNavigation)
            navigateToTab(navController, menuItem.itemId)
            true
        }
        binding.bottomNavigation.setOnItemReselectedListener { menuItem ->
            HapticFeedbacks.performClick(binding.bottomNavigation)
            navigateToTab(navController, menuItem.itemId)
        }
        binding.addButton.setOnClickListener {
            HapticFeedbacks.performClick(binding.addButton)
            navController.navigate(R.id.action_global_add)
        }
        navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.activityToast.dismiss()
            setDockVisible(destination.id !in dockHiddenDestinations)
            val checkedId: Int = when (destination.id) {
                R.id.cardDetailFragment, R.id.accountIdentifiersFragment, R.id.accountsFragment,
                R.id.settingsFragment, R.id.monthFragment -> R.id.homeFragment
                R.id.teachParserFragment -> R.id.notificationsFragment
                R.id.budgetsFragment, R.id.rulesFragment, R.id.counterpartiesFragment,
                R.id.categoriesFragment -> R.id.spendsFragment
                R.id.counterpartyDetailFragment -> {
                    val previousId: Int? = navController.previousBackStackEntry?.destination?.id
                    if (previousId == R.id.notificationsFragment) {
                        R.id.notificationsFragment
                    } else {
                        R.id.spendsFragment
                    }
                }
                else -> destination.id
            }
            val menu = binding.bottomNavigation.menu
            for (index in 0 until menu.size()) {
                val item = menu.getItem(index)
                if (item.itemId == checkedId) {
                    item.isChecked = true
                    break
                }
            }
        }
        if (savedInstanceState == null) {
            openCardFromIntent(intent)
            maybeOpenFirstRun(navController)
        }
    }

    override fun onNewIntent(intent: Intent): Unit {
        super.onNewIntent(intent)
        setIntent(intent)
        openCardFromIntent(intent)
    }

    fun showFeedbackToast(model: ToastModel, onAction: (() -> Unit)?): Unit {
        binding.activityToast.show(model, onAction)
    }

    fun dismissFeedbackToast(): Unit {
        binding.activityToast.dismiss()
    }

    fun updateInboxBadge(pendingCount: Int): Unit {
        val badge = binding.bottomNavigation.getOrCreateBadge(R.id.notificationsFragment)
        if (pendingCount > 0) {
            badge.isVisible = true
            badge.number = pendingCount
        } else {
            badge.isVisible = false
            badge.clearNumber()
        }
    }

    private fun setDockVisible(visible: Boolean): Unit {
        binding.bottomDock.visibility = if (visible) View.VISIBLE else View.GONE
        binding.navHostFragment.updateLayoutParams<ConstraintLayout.LayoutParams> {
            bottomToTop = if (visible) binding.bottomDock.id else ConstraintLayout.LayoutParams.UNSET
            bottomToBottom = if (visible) ConstraintLayout.LayoutParams.UNSET else ConstraintLayout.LayoutParams.PARENT_ID
        }
        binding.activityToast.updateLayoutParams<ConstraintLayout.LayoutParams> {
            bottomToTop = if (visible) binding.bottomDock.id else ConstraintLayout.LayoutParams.UNSET
            bottomToBottom = if (visible) ConstraintLayout.LayoutParams.UNSET else ConstraintLayout.LayoutParams.PARENT_ID
        }
    }

    private fun navigateToTab(navController: NavController, destinationId: Int): Unit {
        val options: NavOptions = NavOptions.Builder()
            .setPopUpTo(navController.graph.startDestinationId, false)
            .setLaunchSingleTop(true)
            .build()
        navController.navigate(destinationId, null, options)
    }

    private fun openCardFromIntent(intent: Intent): Unit {
        val accountId: String = intent.getStringExtra(StatementDueScheduler.EXTRA_ACCOUNT_ID)
            ?.takeIf { id -> id.isNotBlank() } ?: return
        intent.removeExtra(StatementDueScheduler.EXTRA_ACCOUNT_ID)
        val navHostFragment: NavHostFragment =
            supportFragmentManager.findFragmentById(binding.navHostFragment.id) as NavHostFragment
        val navController: NavController = navHostFragment.navController
        navController.navigate(
            R.id.action_global_cardDetail,
            CardDetailFragment.args(accountId)
        )
    }

    private fun maybeOpenFirstRun(navController: NavController): Unit {
        val preferences: FirstRunPreferences = FirstRunPreferences(applicationContext)
        if (preferences.hasBeenSeen()) {
            return
        }
        val isListenerEnabled: Boolean = NotificationManagerCompat
            .getEnabledListenerPackages(applicationContext)
            .contains(packageName)
        lifecycleScope.launch {
            val application: FtrackerApplication = application as FtrackerApplication
            val transactions: List<TransactionEntity> =
                application.accountRepository.observeActiveTransactions().first()
            val hasLedgerRows: Boolean = transactions.any { transaction ->
                transaction.deletedAtEpochMs == null && transaction.isReviewed
            }
            val shouldShow: Boolean = FirstRunGate.shouldShow(
                hasNotificationAccess = isListenerEnabled,
                hasLedgerRows = hasLedgerRows,
                hasBeenSeen = preferences.hasBeenSeen()
            )
            preferences.markSeen()
            if (shouldShow && navController.currentDestination?.id == R.id.homeFragment) {
                navController.navigate(R.id.action_global_firstRun)
            }
        }
    }
}
