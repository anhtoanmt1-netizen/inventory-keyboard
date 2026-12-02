package com.inventory.scannerkeyboard

/**
 * Giao diện gốc (mặc định) của ứng dụng, lấy từ bản xuất giao diện do chủ dự án thiết kế (2 bảng Scan và Bàn phím riêng,
 * phím Space có ảnh "SPX"). Dùng khi chưa lưu giao diện nào, khi bấm "Khôi phục mặc định" và khi tạo giao diện mới từ đầu.
 * Ảnh phím Space nằm trong res/raw/default_space.jpg và được chép vào thư mục ảnh giao diện khi cần (xem ThemeStore.imageDir).
 */
object DefaultTheme {
    const val ID = "default"
    const val IMAGE = "default_space.jpg"

    private const val JSON = """{"active":"default","themes":[{"id":"default","name":"Giao diện 1 (gốc)","scan":{"cornerDp":0,"gapDp":0,"borderDp":0,"borderColor":1728053247,"keyColor":-13222059,"specialColor":-12498075,"accentColor":-2326686,"keyAlpha":99,"depthDp":0,"shadowDp":0,"shadowColor":-16777216,"glossPct":0,"bgType":0,"bgColor1":-14472645,"bgColor2":-12498075,"bgAngle":90,"bgImage":null,"bgBrightness":100,"bgContrast":100,"bgBlur":0,"bgMode":0,"bgPosX":50,"bgPosY":50,"fontFamily":0,"fontWeight":660,"fontScale":120,"textColor":-1775375,"iconColor":-1,"textShadow":0,"textShadowColor":-1291845632,"textRaise":0,"fxBounce":true,"fxBounceScale":95,"fxElastic":false,"fxRipple":true,"fxFlash":false,"fxSparks":true,"fxSparkCount":20,"fxColor":-1159891,"fxIntensity":70,"fxDuration":450,"lightFx":0,"lightColor":-11688961,"lightColor2":-37941,"lightIntensity":80,"lightSpeed":30,"lightSpread":4,"motionFx":1,"motionSpeed":100,"motionSize":100,"motionDensity":100,"motionBrightness":80,"motionBlur":4,"layoutWidth":100,"layoutAlign":1,"layoutOneHand":0,"layoutAuto":false,"layoutBottom":0},"kb":{"cornerDp":4,"gapDp":0,"borderDp":1,"borderColor":1711276032,"keyColor":-13222059,"specialColor":-8748655,"accentColor":-1159891,"keyAlpha":100,"depthDp":1,"shadowDp":0,"shadowColor":-16777216,"glossPct":5,"bgType":2,"bgColor1":-16777216,"bgColor2":-12498075,"bgAngle":90,"bgImage":null,"bgBrightness":100,"bgContrast":100,"bgBlur":0,"bgMode":0,"bgPosX":50,"bgPosY":50,"fontFamily":0,"fontWeight":600,"fontScale":130,"textColor":-1775375,"iconColor":-1,"textShadow":0,"textShadowColor":-1291845632,"textRaise":0,"fxBounce":true,"fxBounceScale":95,"fxElastic":true,"fxRipple":true,"fxFlash":false,"fxSparks":true,"fxSparkCount":20,"fxColor":-1159891,"fxIntensity":70,"fxDuration":450,"lightFx":0,"lightColor":-11688961,"lightColor2":-37941,"lightIntensity":80,"lightSpeed":30,"lightSpread":4,"motionFx":0,"motionSpeed":100,"motionSize":100,"motionDensity":100,"motionBrightness":80,"motionBlur":4,"layoutWidth":100,"layoutAlign":1,"layoutOneHand":0,"layoutAuto":false,"layoutBottom":0},"space":{"weight":70,"swipe":true,"swipeStep":15,"swipeHaptic":true,"custom":true,"cornerDp":7,"borderDp":0,"borderColor":1711276032,"color":-16777216,"alpha":100,"depthDp":2,"shadowDp":10,"shadowColor":-16777216,"glossPct":0,"image":"default_space.jpg","imgMode":0,"imgAlpha":100,"imgPosX":50,"imgPosY":34,"labelMode":0,"labelText":"SPX","labelSize":14,"labelColor":-1775375,"fontFamily":0,"fontWeight":500,"letterSpacing":0,"labelShadow":0}}]}"""

    private val state: ThemeState by lazy { ThemeStore.parse(JSON) }

    val theme: KbTheme get() = state.themes.first()
    val scan: PanelStyle get() = theme.scan
    val kb: PanelStyle get() = theme.kb
    val space: SpaceStyle get() = theme.space

    fun state(): ThemeState = state
}
