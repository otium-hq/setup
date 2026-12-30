package run.otium.setup

/** What setup shows. */
enum class Page {
    LANGUAGE,
    WIFI,
    LOOKING,
    YOUR_HOME,
    LOCK,
    PROGRESS,
    STATUS,
    ;

    companion object {
        /** `refused` is the code the home said no to: only a new press of its button helps. */
        fun of(looking: Boolean, online: Boolean, invite: Invite?, lockDue: Boolean, refused: String? = null, busy: Boolean = false, languageDue: Boolean = false): Page = when {
            looking && languageDue -> LANGUAGE
            looking && !online -> WIFI
            looking && (invite == null || invite.code == refused) -> LOOKING
            looking -> YOUR_HOME
            lockDue -> LOCK
            busy -> PROGRESS
            else -> STATUS
        }
    }
}
