package com.coooolfan.xiaomialbumsyncer.utils

/**
 * 语义化版本比较工具。
 *
 * 仅比较数字主体（如 `1.2.3`），忽略前导 `v` 与预发布/构建后缀（`-rc.1`、`+build`）。
 * 预发布后缀按「低于同主体正式版」处理：`1.2.0-rc.1` < `1.2.0`。
 */
object VersionCompare {

    /** latest 是否比 current 更新。无法解析（如 "dev"）或相等时返回 false。 */
    fun isNewer(latest: String, current: String): Boolean = compare(latest, current) > 0

    /** 返回正数表示 a>b，负数表示 a<b，0 表示相等或任一无法解析。 */
    fun compare(a: String, b: String): Int {
        val pa = parse(a) ?: return 0
        val pb = parse(b) ?: return 0
        val (na, prea) = pa
        val (nb, preb) = pb
        val len = maxOf(na.size, nb.size)
        for (i in 0 until len) {
            val x = na.getOrElse(i) { 0 }
            val y = nb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        // 数字主体相同：有预发布后缀者更低
        return when {
            prea == preb -> 0
            prea && !preb -> -1
            !prea && preb -> 1
            else -> 0
        }
    }

    /** 解析为 (数字段列表, 是否含预发布后缀)。无数字主体返回 null。 */
    private fun parse(raw: String): Pair<List<Int>, Boolean>? {
        val v = raw.trim().removePrefix("v").removePrefix("V")
        if (v.isEmpty()) return null
        // 去掉构建元数据
        val noBuild = v.substringBefore('+')
        val core = noBuild.substringBefore('-')
        val prerelease = noBuild.contains('-')
        val parts = core.split('.')
        val nums = parts.map { it.toIntOrNull() ?: return null }
        if (nums.isEmpty()) return null
        return nums to prerelease
    }
}
