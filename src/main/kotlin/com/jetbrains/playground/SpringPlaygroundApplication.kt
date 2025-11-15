package com.jetbrains.playground

import jakarta.annotation.PostConstruct
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity

@ConfigurationProperties(prefix = "my")
data class Cfg(
  val myValue: Map<String, Any>
)

@EnableConfigurationProperties(
  value = [Cfg::class]
)
@EnableMethodSecurity
@SpringBootApplication
class SpringPlaygroundApplication

fun main(args: Array<String>) {
  runApplication<SpringPlaygroundApplication>(*args)
}

@Configuration
class MyConfig(
  private val cfg: Cfg,
) {

  @PostConstruct
  fun init() {
    println("myValue: $cfg")
  }
}
