package com.worddrill.app.widget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.worddrill.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WordDrillWidgetTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun liteDoesNotExposeLegacyWidgetOrShortcuts() {
        val pm = context.packageManager
        val widgets = pm.queryBroadcastReceivers(
            Intent("android.appwidget.action.APPWIDGET_UPDATE").setPackage(context.packageName), 0,
        )
        assertTrue(widgets.none { it.activityInfo.name == WordDrillWidgetProvider::class.java.name })
        val info = pm.getActivityInfo(ComponentName(context, com.worddrill.app.ui.MainActivity::class.java),
            PackageManager.GET_META_DATA)
        assertTrue(info.metaData?.containsKey("android.app.shortcuts") != true)
    }

    @Test
    fun widget2x2LayoutInflatesRequiredViews() {
        val view = LayoutInflater.from(context).inflate(R.layout.widget_worddrill_2x2, null, false)
        assertNotNull(view.findViewById<android.view.View>(R.id.widget_root))
        assertNotNull(view.findViewById<TextView>(R.id.widget_book_name))
        assertNotNull(view.findViewById<TextView>(R.id.widget_streak_badge))
        assertNotNull(view.findViewById<ImageView>(R.id.widget_ring))
        assertNotNull(view.findViewById<TextView>(R.id.widget_due_count))
        assertNotNull(view.findViewById<TextView>(R.id.widget_pack_status))
        assertNotNull(view.findViewById<TextView>(R.id.widget_action_hint))
        assertNotNull(view.findViewById<android.view.View>(R.id.widget_btn_flashcard))
        assertNotNull(view.findViewById<ImageView>(R.id.widget_flashcard_icon))
        assertNotNull(view.findViewById<TextView>(R.id.widget_btn_flashcard_text))
    }

    @Test
    fun buildProgressRingBitmapGeneratesSquareBitmapAcrossStates() {
        listOf(0 to 30, 12 to 30, 40 to 30).forEach { (answered, goal) ->
            val bitmap = WordDrillWidgetProvider.buildProgressRingBitmap(
                context = context,
                answered = answered,
                goal = goal,
                brandColor = Color.BLUE,
                isDark = answered == 40,
            )
            assertTrue(bitmap.width >= 112)
            assertEquals(bitmap.width, bitmap.height)
        }
    }
}
