package com.ftracker.mobile.gallery

import android.content.res.Configuration
import android.os.Bundle
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.applySystemBarInsets
import com.ftracker.mobile.core.ui.components.SheetHeaderView
import com.ftracker.mobile.core.ui.components.setLoading
import com.ftracker.mobile.databinding.ActivityComponentGalleryBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.IndeterminateDrawable

class ComponentGalleryActivity : AppCompatActivity() {
    private lateinit var binding: ActivityComponentGalleryBinding

    override fun onCreate(savedInstanceState: Bundle?): Unit {
        super.onCreate(savedInstanceState)
        binding = ActivityComponentGalleryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()
        val isNight: Boolean = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        binding.galleryThemeToggle.check(
            if (isNight) R.id.galleryThemeDark else R.id.galleryThemeLight
        )
        binding.galleryThemeToggle.addOnButtonCheckedListener { _, checkedId: Int, isChecked: Boolean ->
            if (!isChecked) {
                return@addOnButtonCheckedListener
            }
            val mode: Int = if (checkedId == R.id.galleryThemeDark) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
            if (delegate.localNightMode != mode) {
                delegate.localNightMode = mode
            }
        }
        GallerySamples.bindChrome(binding)
        GallerySamples.populate(binding.galleryContent)
        binding.galleryLoadingButton.setLoading(true)
        binding.galleryLoadingToggle.setOnClickListener {
            val isSpinner: Boolean = binding.galleryLoadingButton.icon is IndeterminateDrawable<*>
            binding.galleryLoadingButton.setLoading(!isSpinner)
        }
        binding.galleryBottomNav.selectedItemId = R.id.galleryNavHome
        binding.galleryBottomNav.getOrCreateBadge(R.id.galleryNavInbox).number = 7
        binding.galleryOpenSheet.setOnClickListener { showSampleSheet() }
        binding.galleryFieldNoteInput.requestFocus()
        binding.galleryFieldError.error = getString(R.string.gallery_amount_error)
    }

    private fun showSampleSheet(): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(this)
        val header: SheetHeaderView = SheetHeaderView(this)
        header.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        header.bind(getString(R.string.gallery_sheet_title))
        header.setOnCloseClick { dialog.dismiss() }
        dialog.setContentView(header)
        dialog.show()
    }
}
