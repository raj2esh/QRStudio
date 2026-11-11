package app.qrstudio.domain

/**
 * Where advertising is allowed. No ad SDK is bundled in this build (needs AdMob credentials + UMP consent
 * and would add the INTERNET permission), but the rules are encoded and tested so a future integration cannot violate them.
 */
object AdPolicy {
    /** Routes on which a banner may be shown. Never on camera, editing, generated-code, export or scan-result screens. */
    private val BANNER_OK = setOf("home", "codes", "settings")
    fun bannerAllowed(route: String?) = route != null && route in BANNER_OK
    /** Interstitials only after every [EVERY] completed workflows, and only when no screen is mid-task. */
    const val EVERY = 5
    fun interstitialDue(completedWorkflows: Int, midTask: Boolean) = !midTask && completedWorkflows > 0 && completedWorkflows % EVERY == 0
}
