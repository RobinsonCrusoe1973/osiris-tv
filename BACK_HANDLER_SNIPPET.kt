private var lastBackPressMs = 0L
private val doubleBackWindowMs = 450L

// 1x BACK: ukrywa OSD; gdy OSD ukryte -> lista kanalow z podgladem.
// 2x BACK szybko (<= 450 ms): wyjscie do menu glownego.
fun onPlayerBackPressed(
    isOsdVisible: Boolean,
    hideOsd: () -> Unit,
    showChannelDrawerWithPreview: () -> Unit,
    exitToMainMenu: () -> Unit
): Boolean {
    if (isOsdVisible) {
        hideOsd()
        lastBackPressMs = 0L
        return true
    }
    val now = android.os.SystemClock.elapsedRealtime()
    return if (now - lastBackPressMs <= doubleBackWindowMs) {
        lastBackPressMs = 0L
        exitToMainMenu()
        true
    } else {
        lastBackPressMs = now
        showChannelDrawerWithPreview()
        true
    }
}
