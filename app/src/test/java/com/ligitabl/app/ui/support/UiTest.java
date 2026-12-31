package com.ligitabl.app.ui.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;

/**
 * A browser test against the running app. Every UI class uses exactly this and no
 * {@code @MockBean}, so the whole suite shares one Spring context.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Tag("ui")
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "ligitabl.rate-limit.requests-per-minute=100000",
            "ligitabl.turnstile.enabled=false",
            "ligitabl.email.season-welcome.enabled=false",
            // `make` exports the local env files, which can hold a live mail key.
            "ligitabl.email.provider=logging"
        })
@Import(UiTestConfig.class)
@ExtendWith(PlaywrightExtension.class)
public @interface UiTest {}
