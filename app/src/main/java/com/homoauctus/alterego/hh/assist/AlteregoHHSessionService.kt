package com.homoauctus.alterego.hh.assist

import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/** Creates one [AlteregoHHSession] per assistant invocation. */
class AlteregoHHSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AlteregoHHSession(this)
}
