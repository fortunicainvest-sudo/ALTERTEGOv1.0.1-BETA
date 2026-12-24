package com.homoauctus.alterego.hh.localintent

import android.content.Context

/** Reads the contract files bundled in the APK (app/src/main/assets/localintent/). */
object LocalIntentAssets {
    const val GRAMMAR_PATH = "localintent/proposal.gbnf"
    const val SCHEMA_PATH = "localintent/proposal_schema.v2.json"

    fun read(context: Context, path: String): String =
        context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
}
