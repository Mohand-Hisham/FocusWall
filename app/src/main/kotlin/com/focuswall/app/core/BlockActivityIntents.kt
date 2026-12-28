package com.focuswall.app.core

import android.content.Context
import android.content.Intent
import com.focuswall.app.ui.block.BlockActivity

object BlockActivityIntents {
    fun show(context: Context): Intent = Intent(context, BlockActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun home(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
