package cn.funthrive.gravbit.ui

private val texToken = Regex("""\\([A-Za-z]+|[\\{}& ,;!])""")
private val previewSymbols = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "Delta" to "Δ", "theta" to "θ",
    "lambda" to "λ", "mu" to "μ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "phi" to "φ",
    "varphi" to "φ", "omega" to "ω", "epsilon" to "ε", "varepsilon" to "ε", "tau" to "τ",
    "infty" to "∞", "partial" to "∂", "int" to "∫", "sum" to "∑", "prod" to "∏",
    "cdot" to "·", "times" to "×", "pm" to "±", "le" to "≤", "leq" to "≤", "ge" to "≥",
    "geq" to "≥", "ne" to "≠", "neq" to "≠", "approx" to "≈", "to" to "→",
    "tan" to "tan ", "cot" to "cot ", "csc" to "csc ", "sin" to "sin ", "cos" to "cos ",
    "log" to "log ", "ln" to "ln ", "quad" to " ", "qquad" to "  ",
    "left" to "", "right" to "", "," to " ", ";" to " ", "!" to "", " " to " ",
    "\\" to "\n", "{" to "{", "}" to "}", "&" to "&",
)
private val previewFraction = Regex("""\\frac(?:\{([^{}]+)\}|([0-9A-Za-z]))\s*(?:\{([^{}]+)\}|([0-9A-Za-z]))""")
private val previewRoot = Regex("""\\sqrt\{([^{}]+)\}""")
private val previewScript = Regex("""([_^])(?:\{([0-9]+)\}|([0-9])(?![0-9]))""")
private const val superscriptDigits = "⁰¹²³⁴⁵⁶⁷⁸⁹"
private const val subscriptDigits = "₀₁₂₃₄₅₆₇₈₉"
private val environment = Regex("""\\(begin|end)\{([A-Za-z*]+)\}""")
private val alignmentMark = Regex(""" *(?<!\\)& *""")
private val previewEnvironments = setOf(
    "aligned", "alignedat", "gathered", "split", "cases", "dcases",
    "matrix", "pmatrix", "bmatrix", "Bmatrix", "vmatrix", "Vmatrix", "smallmatrix",
)

/** Cheap native text for the current chunk. Unknown or incomplete TeX remains readable as source. */
internal fun formulaPreview(tex: String): String {
    var aligned = false
    val withoutEnvironment = environment.replace(tex) { match ->
        if (match.groupValues[2] in previewEnvironments) {
            aligned = true
            ""
        } else match.value
    }
    val readable = if (aligned) alignmentMark.replace(withoutEnvironment, " ") else withoutEnvironment
    val fractions = previewFraction.replace(readable) { match ->
        val numerator = match.groupValues[1].ifEmpty { match.groupValues[2] }
        val denominator = match.groupValues[3].ifEmpty { match.groupValues[4] }
        fun group(value: String) = if (value.all { it.isLetterOrDigit() || it in "^_" }) value else "($value)"
        "${group(numerator)}/${group(denominator)}"
    }
    val roots = previewRoot.replace(fractions) { "√(${it.groupValues[1]})" }
    val symbols = texToken.replace(roots) { previewSymbols[it.groupValues[1]] ?: it.value }
    return previewScript.replace(symbols) { match ->
        val alphabet = if (match.value.startsWith('^')) superscriptDigits else subscriptDigits
        val digits = match.groupValues[2].ifEmpty { match.groupValues[3] }
        buildString(digits.length) {
            for (digit in digits) append(alphabet[digit - '0'])
        }
    }.trim()
}

/** Build an optional layout request from arrived tokens. The synthetic closing tokens never reach selection or export. */
internal fun provisionalFormula(tex: String, display: Boolean): MathRender.Formula? {
    val body = tex.trim()
    if (body.isEmpty() || body.length > 2_048) return null
    val environments = ArrayDeque<String>()
    for (match in environment.findAll(body)) {
        val name = match.groupValues[2]
        if (match.groupValues[1] == "begin") environments.addLast(name)
        else if (environments.removeLastOrNull() != name) return null
    }
    if (environments.any { it !in previewEnvironments }) return null
    var braces = 0
    var index = 0
    while (index < body.length) {
        when (body[index]) {
            '\\' -> index++
            '{' -> braces++
            '}' -> if (--braces < 0) return null
        }
        index++
    }
    if (braces > 12 || body.endsWith('\\') || body.last() in "^_") return null
    val request = buildString {
        append(body)
        repeat(braces) { append('}') }
        for (name in environments.reversed()) append("\\end{").append(name).append('}')
    }
    return MathRender.Formula(request, display)
}
