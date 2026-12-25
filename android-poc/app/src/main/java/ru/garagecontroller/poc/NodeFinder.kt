package ru.garagecontroller.poc

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

data class ClickAttemptResult(
    val success: Boolean,
    val summary: String
)

object NodeFinder {

    private val digitViewIdTokens: Map<String, List<String>> = mapOf(
        "0" to listOf("zero", "digit_0", "btn_0", "key_0"),
        "1" to listOf("one", "digit_1", "btn_1", "key_1"),
        "2" to listOf("two", "digit_2", "btn_2", "key_2"),
        "3" to listOf("three", "digit_3", "btn_3", "key_3"),
        "4" to listOf("four", "digit_4", "btn_4", "key_4"),
        "5" to listOf("five", "digit_5", "btn_5", "key_5"),
        "6" to listOf("six", "digit_6", "btn_6", "key_6"),
        "7" to listOf("seven", "digit_7", "btn_7", "key_7"),
        "9" to listOf("nine", "digit_9", "btn_9", "key_9"),
        "*" to listOf("star", "asterisk", "digit_star"),
        "#" to listOf("pound", "hash", "digit_pound")
    )

    private val digitContentDescriptions: Map<String, List<String>> = mapOf(
        "*" to listOf("*", "star", "звездоч", "звёздоч"),
        "#" to listOf("#", "pound", "hash", "решет", "решёт")
    )

    fun dumpVisibleWindows(service: AccessibilityService, selfPackage: String): String {
        val sb = StringBuilder()
        val roots = collectCandidateRoots(service, selfPackage)
        if (roots.isEmpty()) {
            return "Не найдено ни одного доступного окна (кроме самого PoC)."
        }

        roots.forEachIndexed { idx, (label, root) ->
            val pkg = root.packageName?.toString().orEmpty()
            sb.appendLine("--- Окно #$idx [$label] package=$pkg ---")
            val visited = mutableListOf<String>()
            walkNode(root, 0, visited, maxLines = 180)
            visited.forEach { sb.appendLine(it) }
            if (visited.size >= 180) {
                sb.appendLine("... (обрезано до 180 узлов)")
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    fun findAndClickKeypadToggle(
        service: AccessibilityService,
        selfPackage: String
    ): ClickAttemptResult {
        val roots = collectCandidateRoots(service, selfPackage)
        if (roots.isEmpty()) {
            return ClickAttemptResult(false, "Окно вызова недоступно (roots пусты)")
        }

        for ((label, root) in roots) {
            val pkg = root.packageName?.toString().orEmpty()
            val match = findFirst(root) { node ->
                val text = normalize(node.text?.toString())
                val desc = normalize(node.contentDescription?.toString())
                val viewId = node.viewIdResourceName?.lowercase().orEmpty()

                val textMatch = text.contains("клавиатур") ||
                    text.contains("dialpad") ||
                    text.contains("keypad")
                val descMatch = desc.contains("клавиатур") ||
                    desc.contains("dialpad") ||
                    desc.contains("keypad")
                val idMatch = viewId.contains("dialpad") ||
                    viewId.contains("keypad")

                textMatch || descMatch || idMatch
            }

            if (match != null) {
                return clickNodeOrParent(
                    node = match,
                    context = "Окно=[$label] pkg=$pkg кнопка=Клавиатура"
                )
            }
        }

        return ClickAttemptResult(
            false,
            "Кнопка «Клавиатура» не найдена. Сделайте «Снимок UI» и пришлите список узлов."
        )
    }

    fun findAndClickDigit(
        service: AccessibilityService,
        selfPackage: String,
        digit: String
    ): ClickAttemptResult {
        val roots = collectCandidateRoots(service, selfPackage)
        if (roots.isEmpty()) {
            return ClickAttemptResult(false, "Окно вызова недоступно (roots пусты)")
        }

        val idTokens = digitViewIdTokens[digit].orEmpty()
        val extraDescs = digitContentDescriptions[digit].orEmpty()

        for ((label, root) in roots) {
            val pkg = root.packageName?.toString().orEmpty()

            // 1. Приоритет: точное совпадение по viewId (например, :id/one, :id/pound)
            val byId = findFirst(root) { node ->
                val fullId = node.viewIdResourceName?.lowercase().orEmpty()
                val localId = fullId.substringAfterLast("/", "")
                localId.isNotEmpty() && idTokens.any { token ->
                    localId == token || localId.endsWith("_$token")
                }
            }
            if (byId != null) {
                return clickNodeOrParent(
                    node = byId,
                    context = "Окно=[$label] pkg=$pkg матч=viewId цифра='$digit'"
                )
            }

            // 2. Совпадение по contentDescription (у Google Phone часто "1, ", "2, ABC", "2 ABC", "*", "#")
            val byDesc = findFirst(root) { node ->
                val rawDesc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                if (rawDesc.isEmpty()) return@findFirst false
                rawDesc == digit ||
                    rawDesc.startsWith("$digit,") ||
                    rawDesc.startsWith("$digit ") ||
                    rawDesc.startsWith("$digit\n") ||
                    extraDescs.any { rawDesc.contains(it) }
            }
            if (byDesc != null) {
                return clickNodeOrParent(
                    node = byDesc,
                    context = "Окно=[$label] pkg=$pkg матч=contentDesc цифра='$digit'"
                )
            }

            // 3. Совпадение по тексту узла ("1", "2", "*", "#")
            val byText = findFirst(root) { node ->
                val text = normalize(node.text?.toString())
                text == digit
            }
            if (byText != null) {
                return clickNodeOrParent(
                    node = byText,
                    context = "Окно=[$label] pkg=$pkg матч=text цифра='$digit'"
                )
            }
        }

        return ClickAttemptResult(
            false,
            "Кнопка цифры '$digit' не найдена. Убедитесь, что клавиатура открыта, и сделайте «Снимок UI»."
        )
    }

    private fun clickNodeOrParent(
        node: AccessibilityNodeInfo,
        context: String
    ): ClickAttemptResult {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= 4) {
            if (current.isClickable && current.isEnabled) {
                val ok = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                val info = describeShort(current)
                return ClickAttemptResult(
                    success = ok,
                    summary = "$context depth=$depth $info -> ACTION_CLICK=$ok"
                )
            }
            current = current.parent
            depth++
        }

        val info = describeShort(node)
        return ClickAttemptResult(
            success = false,
            summary = "$context найден узел, но ни он, ни 4 родителя не clickable: $info"
        )
    }

    private fun collectCandidateRoots(
        service: AccessibilityService,
        selfPackage: String
    ): List<Pair<String, AccessibilityNodeInfo>> {
        val result = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val seenPackages = mutableSetOf<String>()

        service.rootInActiveWindow?.let { active ->
            val pkg = active.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty() && pkg != selfPackage) {
                result.add("active" to active)
                seenPackages.add(pkg)
            }
        }

        val windows = service.windows.orEmpty()
        for (win in windows) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = win.root ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty() && pkg != selfPackage && pkg !in seenPackages) {
                result.add("window" to root)
                seenPackages.add(pkg)
            }
        }
        return result
    }

    private fun walkNode(
        node: AccessibilityNodeInfo,
        depth: Int,
        out: MutableList<String>,
        maxLines: Int
    ) {
        if (out.size >= maxLines || depth > 18) return

        val viewId = node.viewIdResourceName
        val text = node.text?.toString()?.replace("\n", " ")?.trim()
        val desc = node.contentDescription?.toString()?.replace("\n", " ")?.trim()
        val interesting = node.isClickable ||
            !viewId.isNullOrBlank() ||
            !text.isNullOrBlank() ||
            !desc.isNullOrBlank()

        if (interesting) {
            val indent = " ".repeat((depth * 2).coerceAtMost(16))
            out.add("$indent${describeShort(node)}")
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walkNode(child, depth + 1, out, maxLines)
        }
    }

    private fun findFirst(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirst(child, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun describeShort(node: AccessibilityNodeInfo): String {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val cls = node.className?.toString()?.substringAfterLast('.') ?: "?"
        val id = node.viewIdResourceName?.substringAfter("/") ?: "-"
        val txt = node.text?.toString()?.replace("\n", "\\n")?.trim()?.take(28).orEmpty()
        val desc = node.contentDescription?.toString()?.replace("\n", "\\n")?.trim()?.take(28).orEmpty()
        return "$cls id=$id click=${node.isClickable} en=${node.isEnabled} txt='$txt' desc='$desc' [${rect.left},${rect.top}-${rect.right},${rect.bottom}]"
    }

    private fun normalize(raw: String?): String =
        raw.orEmpty()
            .replace("\n", "")
            .replace("\r", "")
            .replace(" ", "")
            .lowercase()
}
