package com.dnyr.ai

import android.app.Application
import android.util.Log
import com.posthog.PostHog
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig

class DnyrApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        val token = BuildConfig.POSTHOG_PROJECT_TOKEN
        val host = BuildConfig.POSTHOG_HOST
        if (token.isBlank() || host.isBlank()) {
            if (BuildConfig.DEBUG) {
                val missing = if (token.isBlank()) "posthog.projectToken" else "posthog.host"
                Log.e(
                    "PostHog",
                    "$missing variable required by PostHog is missing or un-configured, this causes events to be silently missed. This error stops appearing once $missing is configured"
                )
            }
            return
        }

        val config = PostHogAndroidConfig(
            projectToken = token,
            host = host,
        ).apply {
            errorTrackingConfig.autoCapture = true
            logs.serviceName = "dnyr-ai"
            logs.environment = if (BuildConfig.DEBUG) "development" else "production"
        }

        PostHogAndroid.setup(this, config)
        PostHog.logger.info("app started")
    }
}
