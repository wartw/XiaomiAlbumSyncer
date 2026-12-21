package com.coooolfan.xiaomialbumsyncer

import com.coooolfan.xiaomialbumsyncer.utils.AppVersion
import org.babyfish.jimmer.client.EnableImplicitApi
import org.noear.solon.Solon
import org.noear.solon.annotation.SolonMain
import org.noear.solon.scheduling.annotation.EnableScheduling
import org.slf4j.LoggerFactory

@EnableImplicitApi
@SolonMain
@EnableScheduling
class App {
    companion object {
        @JvmStatic
        fun main(args: Array<String>) {
            Solon.start(App::class.java, args)
            val runtime = if (System.getProperty("org.graalvm.nativeimage.imagecode") != null) "native" else "jvm"
            LoggerFactory.getLogger(App::class.java).info(
                "Xiaomi Album Syncer 已启动，当前版本: {} (runtime={}, JVM {})",
                AppVersion.current(), runtime, System.getProperty("java.version"),
            )
        }
    }
}
