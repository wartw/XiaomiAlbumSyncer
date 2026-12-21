package com.coooolfan.xiaomialbumsyncer.utils

import java.util.Properties

/**
 * 应用版本号来源：读取构建时生成的 `version.properties`（`app.version`）。
 * 构建时由 Gradle 写入 `app.version=${project.version}`，读取失败时回退为 "dev"。
 */
object AppVersion {
    fun current(): String = try {
        val props = Properties()
        AppVersion::class.java.classLoader
            .getResourceAsStream("version.properties")
            ?.use { props.load(it) }
        props.getProperty("app.version", "dev")
    } catch (_: Exception) {
        "dev"
    }
}
