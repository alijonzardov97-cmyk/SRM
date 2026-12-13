package com.srm.app

import android.app.Application
import android.content.Context

class SrmApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Loc.wrap(base))
    }
}
