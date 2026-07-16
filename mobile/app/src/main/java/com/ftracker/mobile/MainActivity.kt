package com.ftracker.mobile

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.NavigationUI
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.applySystemBarInsets
import com.ftracker.mobile.databinding.ActivityMainBinding
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    val bottomNavigation: BottomNavigationView
        get() = binding.bottomNavigation

    override fun onCreate(savedInstanceState: Bundle?): Unit {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.navHostFragment.applySystemBarInsets(applyBottom = false)
        binding.bottomNavigation.applySystemBarInsets(applyTop = false)
        val navHostFragment: NavHostFragment =
            supportFragmentManager.findFragmentById(binding.navHostFragment.id) as NavHostFragment
        val navController: NavController = navHostFragment.navController
        binding.bottomNavigation.setOnItemSelectedListener { menuItem ->
            HapticFeedbacks.performClick(binding.bottomNavigation)
            NavigationUI.onNavDestinationSelected(menuItem, navController)
        }
        navController.addOnDestinationChangedListener { _, destination, _ ->
            val menu = binding.bottomNavigation.menu
            for (index in 0 until menu.size()) {
                val item = menu.getItem(index)
                if (item.itemId == destination.id) {
                    item.isChecked = true
                    break
                }
            }
        }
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
}
