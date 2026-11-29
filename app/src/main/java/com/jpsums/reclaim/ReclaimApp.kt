package com.jpsums.reclaim

import android.app.Application
import com.jpsums.reclaim.data.ReclaimDatabase

class ReclaimApp : Application() {
    val db: ReclaimDatabase by lazy { ReclaimDatabase.build(this) }
}
