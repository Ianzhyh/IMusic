package com.ianmusica.android.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToPhotos
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Brightness2
import androidx.compose.material.icons.rounded.Brightness7
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 全应用图标入口。
 *
 * ## 为什么不是直接换 SF Symbols
 *
 * MeiloX 用的 `glasmio-icons` 需要 Kotlin 2.4.21 + `sfcompose`，本项目 Kotlin 2.0.21
 * 读不了它的 metadata。所以真正的字形仍是 Material —— **但换成 Rounded 变体**。
 *
 * ## 为什么 Rounded 而不是 Outlined
 *
 * SF Symbols 的字形特征是「圆角端点 + 较实的笔画」。Material 的 Outlined 是细描边、
 * 直角端点，在同样 24dp 尺寸下看起来明显更"工程感"也更细。
 * Rounded 是填充式 + 圆角，视觉重量与 SF Symbols 最接近。
 * 这是本项目在不升工具链的前提下**唯一能有真实视觉收益**的图标改动 ——
 * 单纯把 `Icons.Outlined.X` 改名成 `Icons.Outlined.X` 的等价物不会改变任何像素。
 *
 * ## 用法
 *
 * ```kotlin
 * Icon(imageVector = IanIcons.Play, contentDescription = null)
 * ```
 *
 * 之后若要真 SF Symbols，只改这一个文件即可全局切换。
 */
object IanIcons {

    // ── 播放控制 ──
    val Play: ImageVector get() = Icons.Rounded.PlayArrow
    val Pause: ImageVector get() = Icons.Rounded.Pause
    val Next: ImageVector get() = Icons.Rounded.SkipNext
    val Previous: ImageVector get() = Icons.Rounded.SkipPrevious
    val Shuffle: ImageVector get() = Icons.Rounded.Shuffle
    val Repeat: ImageVector get() = Icons.Rounded.Repeat
    val RepeatOne: ImageVector get() = Icons.Rounded.RepeatOne

    // ── 通用操作 ──
    val Add: ImageVector get() = Icons.Rounded.Add
    val Remove: ImageVector get() = Icons.Rounded.Remove
    val Close: ImageVector get() = Icons.Rounded.Close
    val Clear: ImageVector get() = Icons.Rounded.Clear
    val Check: ImageVector get() = Icons.Rounded.Check
    val CheckCircle: ImageVector get() = Icons.Rounded.CheckCircle
    val Delete: ImageVector get() = Icons.Rounded.Delete
    val DeleteOutline: ImageVector get() = Icons.Rounded.DeleteOutline
    val Edit: ImageVector get() = Icons.Rounded.Edit
    val Share: ImageVector get() = Icons.Rounded.Share
    val Copy: ImageVector get() = Icons.Rounded.ContentCopy
    val Search: ImageVector get() = Icons.Rounded.Search
    val Refresh: ImageVector get() = Icons.Rounded.Refresh
    val Restore: ImageVector get() = Icons.Rounded.Restore
    val Replay: ImageVector get() = Icons.Rounded.Replay
    val Restart: ImageVector get() = Icons.Rounded.RestartAlt
    val BackupRestore: ImageVector get() = Icons.Rounded.SettingsBackupRestore
    val Clean: ImageVector get() = Icons.Rounded.CleaningServices

    // ── 导航 ──
    val Menu: ImageVector get() = Icons.Rounded.Menu
    val More: ImageVector get() = Icons.Rounded.MoreHoriz
    val Back: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowBack
    val Forward: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowForward
    val ChevronLeft: ImageVector get() = Icons.Rounded.ChevronLeft
    val ChevronRight: ImageVector get() = Icons.Rounded.ChevronRight
    val ChevronUp: ImageVector get() = Icons.Rounded.KeyboardArrowUp
    val ChevronDown: ImageVector get() = Icons.Rounded.KeyboardArrowDown
    val ExpandMore: ImageVector get() = Icons.Rounded.ExpandMore
    val ArrowUp: ImageVector get() = Icons.Rounded.ArrowUpward
    val ArrowDown: ImageVector get() = Icons.Rounded.ArrowDownward
    val SwapVert: ImageVector get() = Icons.Rounded.SwapVert
    val Undo: ImageVector get() = Icons.AutoMirrored.Rounded.Undo
    val ExitToApp: ImageVector get() = Icons.AutoMirrored.Rounded.ExitToApp
    val List: ImageVector get() = Icons.AutoMirrored.Rounded.List

    // ── 底部导航 ──
    val Home: ImageVector get() = Icons.Rounded.Home
    val Explore: ImageVector get() = Icons.Rounded.Explore
    val Library: ImageVector get() = Icons.Rounded.LibraryMusic
    val MusicNote: ImageVector get() = Icons.Rounded.MusicNote
    val QueueMusic: ImageVector get() = Icons.AutoMirrored.Rounded.QueueMusic
    val PlaylistAdd: ImageVector get() = Icons.AutoMirrored.Rounded.PlaylistAdd
    val KeyboardArrowRight: ImageVector get() = Icons.Rounded.KeyboardArrowRight
    val VolumeMute: ImageVector get() = Icons.AutoMirrored.Rounded.VolumeMute

    // ── 媒体 ──
    val Headphones: ImageVector get() = Icons.Rounded.Headphones
    val Mic: ImageVector get() = Icons.Rounded.Mic
    val Radio: ImageVector get() = Icons.Rounded.Radio
    val VolumeUp: ImageVector get() = Icons.AutoMirrored.Rounded.VolumeUp
    val GraphicEq: ImageVector get() = Icons.Rounded.GraphicEq
    val HighQuality: ImageVector get() = Icons.Rounded.HighQuality
    val Speed: ImageVector get() = Icons.Rounded.Speed
    val Timer: ImageVector get() = Icons.Rounded.Timer
    val Lyrics: ImageVector get() = Icons.Rounded.Lyrics

    // ── 设置 ──
    val Settings: ImageVector get() = Icons.Rounded.Settings
    val Tune: ImageVector get() = Icons.Rounded.Tune
    val Palette: ImageVector get() = Icons.Rounded.Palette
    val Gradient: ImageVector get() = Icons.Rounded.Gradient
    val Colorize: ImageVector get() = Icons.Rounded.Colorize
    val Sun: ImageVector get() = Icons.Rounded.Brightness7
    val Moon: ImageVector get() = Icons.Rounded.Brightness2
    val Bedtime: ImageVector get() = Icons.Rounded.Bedtime
    val LightMode: ImageVector get() = Icons.Rounded.LightMode
    val DarkMode: ImageVector get() = Icons.Rounded.DarkMode
    val Brightness: ImageVector get() = Icons.Rounded.SettingsBrightness
    val Animation: ImageVector get() = Icons.Rounded.Animation
    val TextFields: ImageVector get() = Icons.Rounded.TextFields
    val FormatSize: ImageVector get() = Icons.Rounded.FormatSize
    val LineSpacing: ImageVector get() = Icons.Rounded.FormatLineSpacing
    val Translate: ImageVector get() = Icons.Rounded.Translate
    val Language: ImageVector get() = Icons.Rounded.Language
    val Wifi: ImageVector get() = Icons.Rounded.Wifi

    // ── 内容 ──
    val Favorite: ImageVector get() = Icons.Rounded.Favorite
    val FavoriteBorder: ImageVector get() = Icons.Rounded.FavoriteBorder
    val Star: ImageVector get() = Icons.Rounded.Star
    val History: ImageVector get() = Icons.Rounded.History
    val Schedule: ImageVector get() = Icons.Rounded.Schedule
    val DateRange: ImageVector get() = Icons.Rounded.DateRange
    val Book: ImageVector get() = Icons.Rounded.Book
    val Folder: ImageVector get() = Icons.Rounded.Folder
    val Image: ImageVector get() = Icons.Rounded.Image
    val Camera: ImageVector get() = Icons.Rounded.CameraAlt
    val Layers: ImageVector get() = Icons.Rounded.Layers
    val Widgets: ImageVector get() = Icons.Rounded.Widgets
    val GridView: ImageVector get() = Icons.Rounded.GridView
    val ViewCarousel: ImageVector get() = Icons.Rounded.ViewCarousel
    val Square: ImageVector get() = Icons.Rounded.CropSquare
    val Circle: ImageVector get() = Icons.Rounded.RadioButtonUnchecked
    val Sparkles: ImageVector get() = Icons.Rounded.AutoAwesome

    // ── 下载 / 存储 ──
    val Download: ImageVector get() = Icons.Rounded.Download
    val DownloadDone: ImageVector get() = Icons.Rounded.DownloadDone
    val Cloud: ImageVector get() = Icons.Rounded.Cloud
    val CloudDownload: ImageVector get() = Icons.Rounded.CloudDownload
    val Storage: ImageVector get() = Icons.Rounded.Storage

    // ── 账户 / 状态 ──
    val Person: ImageVector get() = Icons.Rounded.Person
    val Cookie: ImageVector get() = Icons.Rounded.Cookie
    val Lock: ImageVector get() = Icons.Rounded.Lock
    val Visibility: ImageVector get() = Icons.Rounded.Visibility
    val VisibilityOff: ImageVector get() = Icons.Rounded.VisibilityOff
    val Notifications: ImageVector get() = Icons.Rounded.Notifications
    val Info: ImageVector get() = Icons.Rounded.Info
    val Help: ImageVector get() = Icons.AutoMirrored.Rounded.HelpOutline
    val Warning: ImageVector get() = Icons.Rounded.Warning
    val Error: ImageVector get() = Icons.Rounded.ErrorOutline
    val Bug: ImageVector get() = Icons.Rounded.BugReport
    val Checklist: ImageVector get() = Icons.Rounded.Checklist
    val Chat: ImageVector get() = Icons.Rounded.ChatBubbleOutline
    val AddToPhotos: ImageVector get() = Icons.Rounded.AddToPhotos
    val VerticalAlignTop: ImageVector get() = Icons.Rounded.VerticalAlignTop
    val VerticalAlignBottom: ImageVector get() = Icons.Rounded.VerticalAlignBottom

    // ─────────────────────────────────────────────────────────────
    // 与 Material 原名的同义别名。
    //
    // 批量迁移脚本是按 `Icons.Outlined.PlayArrow` → `IanIcons.PlayArrow` 这种
    // **同名替换**写的，所以这里必须提供同名属性，否则调用点会解析不到。
    // 语义化名字（Play / Next / Bug …）保留在上面，新代码优先用它们。
    // ─────────────────────────────────────────────────────────────

    val PlayArrow: ImageVector get() = Play
    val SkipNext: ImageVector get() = Next
    val SkipPrevious: ImageVector get() = Previous
    val ArrowBack: ImageVector get() = Back
    val ArrowForward: ImageVector get() = Forward
    val ArrowUpward: ImageVector get() = ArrowUp
    val ArrowDownward: ImageVector get() = ArrowDown
    val KeyboardArrowUp: ImageVector get() = ChevronUp
    val KeyboardArrowDown: ImageVector get() = ChevronDown
    val ExpandMoreIcon: ImageVector get() = ExpandMore
    val MoreHoriz: ImageVector get() = More
    val CloseIcon: ImageVector get() = Close
    val SearchIcon: ImageVector get() = Search
    val AddIcon: ImageVector get() = Add
    val CheckIcon: ImageVector get() = Check
    val DeleteIcon: ImageVector get() = Delete
    val EditIcon: ImageVector get() = Edit
    val ShareIcon: ImageVector get() = Share
    val RefreshIcon: ImageVector get() = Refresh
    val ReplayIcon: ImageVector get() = Replay
    val RestartAlt: ImageVector get() = Restart
    val SettingsBackupRestore: ImageVector get() = BackupRestore
    val SettingsBrightness: ImageVector get() = Brightness
    val ErrorOutline: ImageVector get() = Error
    val WarningIcon: ImageVector get() = Warning
    val HelpOutline: ImageVector get() = Help
    val BugReport: ImageVector get() = Bug
    val InfoIcon: ImageVector get() = Info
    val PersonIcon: ImageVector get() = Person
    val SettingsIcon: ImageVector get() = Settings
    val TuneIcon: ImageVector get() = Tune
    val PaletteIcon: ImageVector get() = Palette
    val FormatSizeIcon: ImageVector get() = FormatSize
    val FormatLineSpacing: ImageVector get() = LineSpacing
    val TextFieldsIcon: ImageVector get() = TextFields
    val TranslateIcon: ImageVector get() = Translate
    val AnimationIcon: ImageVector get() = Animation
    val GraphicEqIcon: ImageVector get() = GraphicEq
    val HighQualityIcon: ImageVector get() = HighQuality
    val LyricsIcon: ImageVector get() = Lyrics
    val MusicNoteIcon: ImageVector get() = MusicNote
    val QueueMusicIcon: ImageVector get() = QueueMusic
    val LibraryMusic: ImageVector get() = Library
    val HeadphonesIcon: ImageVector get() = Headphones
    val MicIcon: ImageVector get() = Mic
    val RadioIcon: ImageVector get() = Radio
    val VolumeUpIcon: ImageVector get() = VolumeUp
    val VolumeMuteIcon: ImageVector get() = VolumeMute
    val FavoriteIcon: ImageVector get() = Favorite
    val FavoriteBorderIcon: ImageVector get() = FavoriteBorder
    val StarIcon: ImageVector get() = Star
    val HistoryIcon: ImageVector get() = History
    val ScheduleIcon: ImageVector get() = Schedule
    val TimerIcon: ImageVector get() = Timer
    val DateRangeIcon: ImageVector get() = DateRange
    val BookIcon: ImageVector get() = Book
    val FolderIcon: ImageVector get() = Folder
    val ImageIcon: ImageVector get() = Image
    val CameraAlt: ImageVector get() = Camera
    val LayersIcon: ImageVector get() = Layers
    val WidgetsIcon: ImageVector get() = Widgets
    val GridViewIcon: ImageVector get() = GridView
    val ViewCarouselIcon: ImageVector get() = ViewCarousel
    val CropSquare: ImageVector get() = Square
    val RadioButtonUnchecked: ImageVector get() = Circle
    val AutoAwesome: ImageVector get() = Sparkles
    val SparklesIcon: ImageVector get() = Sparkles
    val DownloadIcon: ImageVector get() = Download
    val DownloadDoneIcon: ImageVector get() = DownloadDone
    val CloudIcon: ImageVector get() = Cloud
    val CloudDownloadIcon: ImageVector get() = CloudDownload
    val StorageIcon: ImageVector get() = Storage
    val CookieIcon: ImageVector get() = Cookie
    val LockIcon: ImageVector get() = Lock
    val VisibilityIcon: ImageVector get() = Visibility
    val VisibilityOffIcon: ImageVector get() = VisibilityOff
    val NotificationsIcon: ImageVector get() = Notifications
    val LanguageIcon: ImageVector get() = Language
    val WifiIcon: ImageVector get() = Wifi
    val SwapVertIcon: ImageVector get() = SwapVert
    val UndoIcon: ImageVector get() = Undo
    val ExitToAppIcon: ImageVector get() = ExitToApp
    val CleaningServices: ImageVector get() = Clean
    val ContentCopy: ImageVector get() = Copy
    val AddToPhotosIcon: ImageVector get() = AddToPhotos
    val VerticalAlignTopIcon: ImageVector get() = VerticalAlignTop
    val VerticalAlignBottomIcon: ImageVector get() = VerticalAlignBottom
    val ChecklistIcon: ImageVector get() = Checklist
    val ChatBubbleOutline: ImageVector get() = Chat
    val SpeedIcon: ImageVector get() = Speed
    val BedtimeIcon: ImageVector get() = Bedtime
    val LightModeIcon: ImageVector get() = LightMode
    val DarkModeIcon: ImageVector get() = DarkMode
    val Brightness7: ImageVector get() = Sun
    val Brightness2: ImageVector get() = Moon
    val ColorizeIcon: ImageVector get() = Colorize
    val GradientIcon: ImageVector get() = Gradient
    val ShuffleIcon: ImageVector get() = Shuffle
    val RepeatIcon: ImageVector get() = Repeat
    val RepeatOneIcon: ImageVector get() = RepeatOne
    val PauseIcon: ImageVector get() = Pause
    val MoreIcon: ImageVector get() = More
    val MenuIcon: ImageVector get() = Menu
    val HomeIcon: ImageVector get() = Home
    val ExploreIcon: ImageVector get() = Explore
    val ClearIcon: ImageVector get() = Clear
    val CloseX: ImageVector get() = Close
}
