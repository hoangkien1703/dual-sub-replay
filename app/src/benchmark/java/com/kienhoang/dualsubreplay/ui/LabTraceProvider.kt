package com.kienhoang.dualsubreplay.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Debug
import kotlin.concurrent.thread

/** TEMPORARY, perf-lab branch only: samples the first seconds of a start when the lab asks for it. */
class LabTraceProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val on = ProcessBuilder("getprop", "debug.dualsub.trace").start().inputStream.bufferedReader().readText().trim()
        if (on.isEmpty() || on == "0") return true
        val file = java.io.File(context!!.getExternalFilesDir(null), "lab.trace")
        file.delete()
        Debug.startMethodTracingSampling(file.path, 48 * 1024 * 1024, 1000)
        thread {
            Thread.sleep(on.toLong())
            Debug.stopMethodTracing()
            java.io.File(file.path + ".done").writeText("done")
        }
        return true
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(u: Uri) = null
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
