package run.otium.setup

/** What setup shows. */
enum class Page {
    WIFI,
    LOOKING,
    YOUR_HOME,
    LOCK,
    STATUS,
    ;

    companion object {
        fun of(looking: Boolean, online: Boolean, invite: Invite?, lockDue: Boolean): Page = when {
            looking && !online -> WIFI
            looking && invite == null -> LOOKING
            looking -> YOUR_HOME
            lockDue -> LOCK
            else -> STATUS
        }
    }
}
