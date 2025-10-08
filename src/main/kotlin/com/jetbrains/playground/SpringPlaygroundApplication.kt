package com.jetbrains.playground

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.CommandLineRunner
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.authentication.*
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.Authentication
import org.springframework.security.core.AuthenticationException
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.FilterChainProxy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.*
import org.springframework.stereotype.Component
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.filter.OncePerRequestFilter

@EnableMethodSecurity
@SpringBootApplication
class SpringPlaygroundApplication

fun main(args: Array<String>) {
  runApplication<SpringPlaygroundApplication>(*args)
}

@PreAuthorize("!hasRole('AVOID_ME')")
@RestController
class MyRestController {

  @PreAuthorize("hasRole('REQUIRED')")  // overrides @PreAuthorize on class
  @GetMapping("/secured")
  fun secured(): String = "you called secured"

  @GetMapping("/not-secured")
  fun notSecured(): String = "you called NOT-secured" // will result in 500 - not matched by the security chain
}

@Configuration
class SecurityConfig {

  @Bean
  fun printSecurityFilters(filterChainProxy: FilterChainProxy): CommandLineRunner {
    return CommandLineRunner { args: Array<String?>? ->
      println("=== Spring Security Filters ===")
      for (chain in filterChainProxy.filterChains) {
        println("Filter chain for: $chain")
        for (filter in chain.filters) {
          println(" - " + filter::class.simpleName)
        }
      }
    }
  }

  @Bean
  fun chain(http: HttpSecurity): SecurityFilterChain {
    // or use CustomAuthFilter
    val filter = AuthenticationFilter(
      ProviderManager(CustomAuthenticationProvider()),
      AuthenticationConverter { request: HttpServletRequest ->
        request.getHeader("X-Auth")
          ?.let { CustomAuthenticationToken(it) }
      }
    ).also {
      it.successHandler = AuthenticationSuccessHandler { request, response, authentication ->
        // no op. this is useful for stateful login (e.g. redirect after login)
      }
      it.failureHandler = AuthenticationFailureHandler { request, response, exception ->
        /**
         * this is called when Provider throws an exception
         */
        response.sendError(HttpStatus.UNAUTHORIZED.value(), "Unauthorized 2")
      }
    }

    http {
      securityMatcher("/secured")
      csrf { disable() }
      sessionManagement { sessionCreationPolicy = SessionCreationPolicy.STATELESS }
      authorizeHttpRequests {
        /**
         * This prohibits 'anonymous' users from accessing mathcing resources
         */
        authorize(anyRequest, authenticated)
      }
      exceptionHandling {
        authenticationEntryPoint = AuthenticationEntryPoint { request, response, authException ->
          /**
           * this will be called by ExceptionTranslationFilter
           * no exceptions from the filters will reach here.
           *
           * some built-in authentication filters actually call this manually.
           *
           * (407 here just for demonstration purposes)
           */
          response.sendError(HttpStatus.PROXY_AUTHENTICATION_REQUIRED.value(), "Unauthorized 1")
        }
      }
      /**
       * 1. After Logout filter
       * 2. Before AnonymousAuthenticationFilter (so that an anonymous user can be created)
       * 3. Before ExceptionTranslationFilter, since it only handles Authorization Exceptions
       */
      addFilterBefore<UsernamePasswordAuthenticationFilter>(filter)
    }
    return http.build()
  }
}

class CustomAuthenticationToken(private val header: String) : AbstractAuthenticationToken(null) {
  override fun getCredentials(): Any = header
  override fun getPrincipal(): Any? = null
}

@Component
class CustomAuthenticationProvider : AuthenticationProvider {

  /**
   * Accepts "authentication.authenticated == false"
   * Returns "authentication.authenticated == true"
   */
  override fun authenticate(authentication: Authentication): Authentication {
    val token = authentication.credentials as? String ?: throw BadCredentialsException("Missing signature")
    if (token != "1234") throw BadCredentialsException("Invalid token")
    val authorities = listOf(
      GrantedAuthority { "ROLE_REQUIRED" },
      GrantedAuthority { "ROLE_AVOID_ME" },
    )
    return UsernamePasswordAuthenticationToken("custom-auth", null, authorities)
  }

  override fun supports(authentication: Class<*>): Boolean {
    return CustomAuthenticationToken::class.java.isAssignableFrom(authentication)
  }
}

/// Replacement for AuthenticationFilter

class CustomAuthFilter(
  private val authenticationManager: AuthenticationManager
) : OncePerRequestFilter() {

  override fun doFilterInternal(
    request: HttpServletRequest,
    response: HttpServletResponse,
    filterChain: FilterChain
  ) {
    val header = request.getHeader("X-Auth")
    /**
     * If no header is present, continue with the filter chain - it should reach AnonymousAuthenticationFilter
     */
    if (header != null) {
      try {
        val authResult = authenticationManager.authenticate(CustomAuthenticationToken(header))
        SecurityContextHolder.getContext().authentication = authResult
      } catch (e: AuthenticationException) {
        /**
         * Header is present, but auth is invalid -> send error
         *
         * (Similar to AuthenticationFilter#failureHandler)
         */
        return response.sendError(401)
      }
    }
    filterChain.doFilter(request, response)
  }
}
