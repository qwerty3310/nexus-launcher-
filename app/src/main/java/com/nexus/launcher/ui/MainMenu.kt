package com.nexus.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.launcher.data.BadgeStyle
import com.nexus.launcher.data.GraphicsMode
import com.nexus.launcher.data.LauncherSettings
import kotlin.math.roundToInt

internal enum class MenuSection(val title: String, val label: String, val icon: ImageVector) {
    HOME("Главная", "Главная", Icons.Rounded.Home),
    SETTINGS("Настройки", "Настройки", Icons.Rounded.Settings),
    LOOK("Оформление", "Вид", Icons.Rounded.Wallpaper),
    ACCESS("Доступы", "Доступы", Icons.Rounded.Lock),
    BACKUP("Резервная копия", "Копия", Icons.Rounded.Refresh),
    GUIDE("Гайд", "Гайд", Icons.Rounded.PlayArrow),
    HELP("Помощь", "Помощь", Icons.Rounded.Search),
    ABOUT("О лаунчере", "О нём", Icons.Rounded.Info),
}

/** Everything the menu needs from the launcher: current values and what to do when a button is pressed. */
internal class MenuEnv(
    val settings: LauncherSettings,
    val onSettingsChange: (LauncherSettings) -> Unit,
    val isDefault: Boolean,
    val onMakeDefault: () -> Unit,
    val notificationAccess: Boolean,
    val usageAccess: Boolean,
    val onOpenNotificationSettings: () -> Unit,
    val onOpenUsageSettings: () -> Unit,
    val onOpenAppInfo: () -> Unit,
    val hasWallpaper: Boolean,
    val onPickWallpaper: () -> Unit,
    val onResetWallpaper: () -> Unit,
    val onResetGlass: () -> Unit,
    val onExportBackup: () -> Unit,
    val onImportBackup: () -> Unit,
    val onOpenDrawer: () -> Unit,
    val guideSeen: Boolean,
    val onGuideOpened: () -> Unit,
    val versionName: String,
    val versionCode: Long,
    val report: String,
    val onShareReport: () -> Unit,
    val onCopyReport: () -> Unit,
    val onOpenUrl: (String) -> Unit,
)

/**
 * The launcher's main menu. It opens when the NEXUS icon is tapped; the Home button (when NEXUS is the default
 * launcher) goes straight to the desktop. Sections are chosen on the panel on the left.
 */
@Composable
internal fun MainMenu(
    env: MenuEnv,
    section: MenuSection,
    onSection: (MenuSection) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val scroll = rememberScrollState()
    LaunchedEffect(section) { scroll.scrollTo(0) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.50f)).blockTouches()) {
        Row(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                Modifier
                    .width(76.dp)
                    .fillMaxHeight()
                    .liquidGlass(26.dp, 1f)
                    .blockTouches()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                MenuSection.entries.forEach { item ->
                    RailItem(item, selected = item == section, onClick = { onSection(item) })
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .liquidGlass(28.dp, 1f)
                    .blockTouches()
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(section.title, color = GlassText, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("В пространство", color = Cyan, fontSize = 13.sp) }
                }
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (section) {
                        MenuSection.HOME -> HomeSection(env, onSection, onClose)
                        MenuSection.SETTINGS -> SettingsSection(env)
                        MenuSection.LOOK -> LookSection(env)
                        MenuSection.ACCESS -> AccessSection(env)
                        MenuSection.BACKUP -> BackupSection(env)
                        MenuSection.GUIDE -> GuideSection()
                        MenuSection.HELP -> HelpSection(env)
                        MenuSection.ABOUT -> AboutSection(env)
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun RailItem(section: MenuSection, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Cyan.copy(alpha = 0.20f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(section.icon, null, tint = if (selected) Cyan else GlassText.copy(alpha = 0.8f), modifier = Modifier.size(24.dp))
        Text(section.label, color = if (selected) Cyan else MutedText, fontSize = 10.sp, maxLines = 1)
    }
}

// ------------------------------------------------------------------------------------------------ building blocks

@Composable
private fun Card(
    modifier: Modifier = Modifier,
    tint: Color = Color.White.copy(alpha = 0.07f),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(tint)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun Heading(text: String) = Text(text, color = GlassText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Body(text: String) = Text(text, color = MutedText, fontSize = 12.sp, lineHeight = 17.sp)

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = GlassText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = MutedText, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked, onChange)
    }
}

@Composable
private fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night),
        modifier = modifier,
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier) { Text(text, color = GlassText) }
}

// ------------------------------------------------------------------------------------------------ Home

@Composable
private fun HomeSection(env: MenuEnv, onSection: (MenuSection) -> Unit, onClose: () -> Unit) {
    Card {
        Text("NEXUS Launcher", color = GlassText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Body("Версия ${env.versionName}")
        if (env.isDefault) {
            Text("✓ NEXUS сейчас основной лаунчер. Кнопка «Домой» открывает пространство, а значок NEXUS в списке приложений открывает это меню.", color = Color(0xFF7BE0A0), fontSize = 12.sp, lineHeight = 17.sp)
        } else {
            Body("NEXUS пока не основной лаунчер, поэтому кнопка «Домой» открывает системный. Сделайте NEXUS основным, и «Домой» будет вести прямо в пространство.")
            PrimaryButton("Сделать основным", Modifier.fillMaxWidth(), env.onMakeDefault)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("В пространство", Modifier.weight(1f), onClose)
        SecondaryButton("Все приложения", Modifier.weight(1f)) {
            onClose()
            env.onOpenDrawer()
        }
    }
    if (!env.guideSeen) {
        Card(tint = Cyan.copy(alpha = 0.14f)) {
            Heading("Впервые в NEXUS?")
            Body("Короткий гайд расскажет про жесты, папки, размеры ярлыков, сетку и виджеты.")
            PrimaryButton("Открыть гайд", Modifier.fillMaxWidth()) {
                env.onGuideOpened()
                onSection(MenuSection.GUIDE)
            }
        }
    }
    val granted = listOf(env.isDefault, env.notificationAccess, env.usageAccess).count { it }
    Card {
        Heading("Доступы: $granted из 3")
        Body("Основной лаунчер, уведомления на ярлыках и статистика использования. Ни один из них не обязателен.")
        SecondaryButton("Проверить доступы") { onSection(MenuSection.ACCESS) }
    }
}

// ------------------------------------------------------------------------------------------------ Settings

@Composable
private fun SettingsSection(env: MenuEnv) {
    val s = env.settings
    val change = env.onSettingsChange
    Card {
        SwitchRow("Поворот экрана", "Выключено: лаунчер всегда вертикальный. Включено: он поворачивается вместе с телефоном, если в Android включён автоповорот.", s.allowRotation) {
            change(s.copy(allowRotation = it))
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        SwitchRow("Запоминать положение камеры", "Иначе при возвращении домой пространство будет в центре", s.keepLastPosition) {
            change(s.copy(keepLastPosition = it))
        }
    }
    Card {
        Heading("Масштаб пространства")
        Text("Минимальный: ${(s.minZoom * 100).roundToInt()}%", color = GlassText, fontSize = 13.sp)
        Slider(s.minZoom, { change(s.copy(minZoom = it.coerceAtMost(s.maxZoom - 0.1f))) }, valueRange = 0.2f..1f)
        Text("Максимальный: ${(s.maxZoom * 100).roundToInt()}%", color = GlassText, fontSize = 13.sp)
        Slider(s.maxZoom, { change(s.copy(maxZoom = it.coerceAtLeast(s.minZoom + 0.1f))) }, valueRange = 1.5f..5f)
    }
    Card {
        SwitchRow("Привязка к сетке", "Ярлыки (от 2×2 до 6×6 ячеек) и виджеты встают в ячейки мелкой сетки", s.gridSnap) {
            change(s.copy(gridSnap = it))
        }
        SwitchRow("Показывать сетку при перемещении", "Разметка появляется, пока вы двигаете ярлык или виджет", s.showGrid) {
            change(s.copy(showGrid = it))
        }
    }
    Card {
        Heading("Уведомления на ярлыках")
        Body("Оранжевый знак появляется у приложений, от которых сейчас есть уведомление. Лаунчер узнаёт только название приложения, текст уведомлений он не читает.")
        ChipRow(listOf("Обводка", "Точка", "Выкл"), s.badgeStyle.ordinal) { change(s.copy(badgeStyle = BadgeStyle.entries[it])) }
        if (s.badgeStyle != BadgeStyle.OFF) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (env.notificationAccess) "Доступ к уведомлениям выдан" else "Нужен доступ к уведомлениям, иначе знаки не появятся",
                    color = MutedText,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                if (!env.notificationAccess) TextButton(onClick = env.onOpenNotificationSettings) { Text("Выдать", color = Cyan) }
            }
        }
    }
    Card {
        Heading("Сортировка по запуску и частоте")
        Body(
            if (env.usageAccess) "Доступ к статистике использования выдан: эти режимы доступны в списке «Все приложения»."
            else "Нужен доступ к статистике использования. Без него эти режимы недоступны, и лаунчер не показывает выдуманный порядок.",
        )
        if (!env.usageAccess) SecondaryButton("Выдать доступ", onClick = env.onOpenUsageSettings)
    }
}

// ------------------------------------------------------------------------------------------------ Look

@Composable
private fun LookSection(env: MenuEnv) {
    val s = env.settings
    val change = env.onSettingsChange
    Card {
        Heading("Обои")
        Body("Своя картинка из галереи. Пока обоев нет, используется стандартный фон NEXUS.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Выбрать из галереи", Modifier.weight(1f), env.onPickWallpaper)
            if (env.hasWallpaper) SecondaryButton("Сбросить", Modifier.weight(1f), env.onResetWallpaper)
        }
        SwitchRow("Параллакс обоев", "Фон двигается медленнее ярлыков и создаёт глубину", s.parallax) { change(s.copy(parallax = it)) }
    }
    Card {
        Heading("Качество эффектов")
        GraphicsMode.entries.forEach { mode ->
            val title = when (mode) {
                GraphicsMode.MAXIMUM -> "Максимальный: размытие, блики, наклон телефона"
                GraphicsMode.BALANCED -> "Сбалансированный: лёгкое размытие"
                GraphicsMode.SAVER -> "Энергосбережение: без размытия и анимаций"
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { change(s.copy(graphicsMode = mode)) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = GlassText, modifier = Modifier.weight(1f), fontSize = 13.sp)
                if (s.graphicsMode == mode) Text("✓", color = Cyan, fontWeight = FontWeight.Bold)
            }
        }
    }
    Card {
        Heading("Стекло")
        Body("Настройки применяются сразу, их видно на самой панели меню.")
        SettingSlider("Прозрачность", s.glassOpacity, 0.4f..1.6f) { change(s.copy(glassOpacity = it)) }
        SettingSlider("Сила размытия", s.blurIntensity, 0f..1.6f) { change(s.copy(blurIntensity = it)) }
        SettingSlider("Блики", s.highlightStrength, 0f..1.8f) { change(s.copy(highlightStrength = it)) }
        SettingSlider("Скругление углов", s.cornerScale, 0.4f..1.7f) { change(s.copy(cornerScale = it)) }
        SettingSlider("Интенсивность анимаций", s.animationIntensity, 0f..1.6f) { change(s.copy(animationIntensity = it)) }
        TextButton(onClick = env.onResetGlass) { Text("Сбросить настройки стекла", color = Cyan) }
    }
}

// ------------------------------------------------------------------------------------------------ Access

@Composable
private fun AccessRow(title: String, why: String, granted: Boolean, action: String, onAction: () -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Heading(title)
                Body(why)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (granted) "✓ Выдан" else "Не выдан",
                color = if (granted) Color(0xFF7BE0A0) else Amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (!granted) PrimaryButton(action, Modifier.fillMaxWidth(), onAction)
    }
}

@Composable
private fun AccessSection(env: MenuEnv) {
    AccessRow(
        "Основной лаунчер",
        "Тогда кнопка «Домой» открывает пространство NEXUS.",
        env.isDefault,
        "Сделать основным",
        env.onMakeDefault,
    )
    AccessRow(
        "Доступ к уведомлениям",
        "Нужен только для оранжевых знаков на ярлыках. Читаются названия приложений, а не текст уведомлений.",
        env.notificationAccess,
        "Выдать доступ",
        env.onOpenNotificationSettings,
    )
    AccessRow(
        "Статистика использования",
        "Нужна для сортировки приложений по последнему запуску и частоте. Данные не покидают телефон.",
        env.usageAccess,
        "Выдать доступ",
        env.onOpenUsageSettings,
    )
    Card {
        Heading("Переключатель серый или недоступен?")
        Body("На Android 13 и новее для приложений, установленных из файла APK, доступ к уведомлениям сначала нужно разрешить вручную: откройте сведения о приложении, нажмите ⋮ в правом верхнем углу и выберите «Разрешить ограниченные настройки». После этого вернитесь и выдайте доступ.")
        SecondaryButton("Открыть сведения о приложении", Modifier.fillMaxWidth(), env.onOpenAppInfo)
    }
    Card {
        Heading("Интернет")
        Body("NEXUS не запрашивает доступ к интернету и ничего никуда не отправляет.")
    }
}

// ------------------------------------------------------------------------------------------------ Backup

@Composable
private fun BackupSection(env: MenuEnv) {
    var confirmRestore by remember { mutableStateOf(false) }
    Card {
        Heading("Что сохраняется")
        Body("Расстановка на столе, Избранное и Dock, папки (с фотографиями), виджеты NEXUS, обои и все настройки. Всё это упаковывается в один файл .zip, который вы сами выбираете, куда положить.")
        Body("Виджеты других приложений в копию не входят: их нужно добавить заново, потому что Android выдаёт для них номера отдельно на каждом телефоне.")
    }
    Card {
        Heading("Сохранить")
        Body("Пригодится перед переустановкой, при переходе на другой телефон или планшет.")
        PrimaryButton("Сохранить копию в файл", Modifier.fillMaxWidth(), env.onExportBackup)
    }
    Card {
        Heading("Восстановить")
        Body("Текущая расстановка и настройки будут заменены теми, что в файле.")
        SecondaryButton("Восстановить из файла", Modifier.fillMaxWidth()) { confirmRestore = true }
    }
    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            containerColor = Color(0xFF14243A),
            title = { Text("Восстановить копию?", color = GlassText) },
            text = { Text("Текущая расстановка и настройки будут заменены. Отменить это нельзя.", color = MutedText) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    env.onImportBackup()
                }) { Text("Выбрать файл", color = Cyan) }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Отмена", color = MutedText) } },
        )
    }
}

// ------------------------------------------------------------------------------------------------ Guide

private val GuideCards = listOf(
    "Пространство" to "Бесконечный стол. Один палец двигает его, двумя пальцами меняют масштаб, двойной тап возвращает в центр. Удержите пустое место: откроется меню настройки пространства (ярлыки, виджеты, обои, обзор).",
    "Dock и панель приложений" to "Потяните Dock вверх, откроется панель. Свайп справа налево переключает на «Все приложения», слева направо возвращает назад. Свайп вниз закрывает панель.",
    "Ярлыки" to "Тап открывает приложение. Удержите и отпустите, не двигая, чтобы увидеть меню. Удержите и потяните, чтобы перенести на стол, в Dock или в корзину (приложение при этом не удаляется).",
    "Размеры и сетка" to "В меню ярлыка выберите размер от 2×2 до 6×6 ячеек. Пока вы двигаете ярлык, появляется сетка, а подсвеченный блок показывает, куда он встанет. Ярлыки могут перекрывать друг друга.",
    "Папки" to "Бросьте ярлык ровно в центр другого ярлыка или папки, и получится папка. Она открывается тапом, листается прокруткой или страницами (это выбирается в меню папки) и закрывается тапом по пустому месту или сведением пальцев. На папку можно поставить свою фотографию.",
    "Виджеты" to "Удержите пустое место и выберите «Добавить виджет». Кроме виджетов других приложений есть свои: часы, календарь, лента. Удержите виджет, чтобы двигать его, менять размер или удалить.",
    "Уведомления на ярлыках" to "У приложений с уведомлением появляется оранжевая обводка или точка. Чтобы это работало, выдайте доступ в разделе «Доступы».",
    "Резервная копия" to "Сохраните расстановку и настройки в файл и восстановите на любом устройстве в разделе «Копия».",
)

@Composable
private fun GuideSection() {
    Body("Короткие подсказки по всему, что умеет NEXUS.")
    GuideCards.forEachIndexed { index, (title, text) ->
        Card {
            Text("${index + 1}. $title", color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Body(text)
        }
    }
}

// ------------------------------------------------------------------------------------------------ Help

private val Faq = listOf(
    "Как вернуть системный лаунчер?" to "Настройки Android → Приложения → Приложения по умолчанию → Домашнее приложение, выберите прежний лаунчер. NEXUS можно удалить как обычное приложение.",
    "Не появляются оранжевые знаки уведомлений" to "Выдайте доступ к уведомлениям в разделе «Доступы». На Android 13 и новее сначала разрешите ограниченные настройки в сведениях о приложении (там же описано как).",
    "Пропали плавающее окно и разделение экрана" to "Экран недавних приложений рисует система, и на некоторых прошивках она отключает эти кнопки для сторонних лаунчеров. Проверьте с системным лаунчером: если кнопки вернулись, это ограничение прошивки.",
    "Как создать папку?" to "Бросьте ярлык ровно в центр другого ярлыка или папки (на столе, в Dock или в Избранном). Или удержите ярлык, отпустите и выберите «Создать папку…».",
    "Как убрать ярлык со стола?" to "Перетащите его в корзину, которая появляется при перемещении, или выберите «Убрать с рабочего стола» в меню ярлыка. Приложение останется установленным.",
    "Как изменить размер ярлыка или папки?" to "Удержите ярлык на столе и отпустите, не двигая: в меню выберите размер от 2×2 до 6×6.",
    "Как отключить сетку?" to "Настройки → «Привязка к сетке» и «Показывать сетку при перемещении».",
    "Лаунчер работает медленно" to "Оформление → «Качество эффектов»: выберите «Сбалансированный» или «Энергосбережение».",
)

@Composable
private fun FaqItem(question: String, answer: String) {
    var open by remember { mutableStateOf(false) }
    Card(onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(question, color = GlassText, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(if (open) "−" else "+", color = Cyan, fontSize = 20.sp)
        }
        if (open) Body(answer)
    }
}

@Composable
private fun HelpSection(env: MenuEnv) {
    Faq.forEach { (question, answer) -> FaqItem(question, answer) }
    Card {
        Heading("Сообщить о проблеме")
        Body("Приложение соберёт сведения о версии, телефоне и настройках (без личных данных) в короткий текст. Отправьте его разработчику вместе с описанием того, что пошло не так.")
        Text(env.report, color = GlassText.copy(alpha = 0.8f), fontSize = 11.sp, lineHeight = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Отправить", Modifier.weight(1f), env.onShareReport)
            SecondaryButton("Скопировать", Modifier.weight(1f), env.onCopyReport)
        }
    }
}

// ------------------------------------------------------------------------------------------------ About

private val Changelog = listOf(
    "0.4.0" to "Главное меню с разделами, поворот экрана (по умолчанию выключен), резервная копия, убраны надписи сверху.",
    "0.3.1" to "Возврат ярлыка из папки в Избранное, папка открывается тапом, прозрачные виджеты NEXUS, знаки уведомлений на ярлыках.",
    "0.3.0" to "Папки, размеры ярлыков до 6×6, виджеты NEXUS (часы, календарь, лента), быстрая загрузка значков.",
    "0.2.0" to "Сетка, перетаскивание между столом, Dock и панелью, выбор обоев, размытие фона и блики.",
)

private val Licenses = listOf(
    "Jetpack Compose, AndroidX, значки Material" to "Apache License 2.0",
    "Kotlin и kotlinx.coroutines" to "Apache License 2.0",
)

@Composable
private fun AboutSection(env: MenuEnv) {
    Card {
        Text("NEXUS Launcher", color = GlassText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Body("Версия ${env.versionName} (сборка ${env.versionCode})")
        Body("Лаунчер с бесконечным стеклянным пространством, папками, сеткой и собственными виджетами.")
    }
    Card {
        Heading("Что нового")
        Changelog.forEach { (version, text) ->
            Text(version, color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Body(text)
        }
    }
    Card {
        Heading("Конфиденциальность")
        Body("NEXUS не требует интернета, не собирает и не отправляет данные. Расстановка, настройки, обои и фотографии папок хранятся только на вашем телефоне.")
        Body("Доступ к списку приложений нужен, чтобы показать их на столе. Доступ к статистике использования (если вы его выдали) нужен только для сортировки. Доступ к уведомлениям (если вы его выдали) нужен только чтобы узнать, у каких приложений есть уведомление: их текст не читается и не сохраняется. Резервная копия сохраняется туда, куда вы сами укажете.")
    }
    Card {
        Heading("Лицензии")
        Licenses.forEach { (name, license) ->
            Text(name, color = GlassText, fontSize = 13.sp)
            Body(license)
        }
        SecondaryButton("Текст лицензии Apache 2.0", Modifier.fillMaxWidth()) {
            env.onOpenUrl("https://www.apache.org/licenses/LICENSE-2.0")
        }
    }
}
