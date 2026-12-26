package com.ligitabl.api.ui.support;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.ExtensionContext.Store;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.ReducedMotion;

/**
 * One Chromium per run and a fresh {@link BrowserContext} and {@link Page} per test, injected as a
 * {@code Page} parameter. A failed test leaves a trace and a screenshot in
 * {@code target/playwright/<Class>/}. An uncaught script error fails the test.
 *
 * <p>{@code -Dui.headed=true} and {@code -Dui.slowMo=250} let you watch a run.
 */
public class PlaywrightExtension implements BeforeEachCallback, AfterEachCallback, ParameterResolver {

    private static final Namespace NAMESPACE = Namespace.create(PlaywrightExtension.class);
    private static final double TIMEOUT_MS = 5_000;

    /** Kept in the root store, so JUnit closes it after the last test class. */
    private record SharedBrowser(Playwright playwright, Browser browser) implements Store.CloseableResource {

        static SharedBrowser launch() {
            PlaywrightAssertions.setDefaultAssertionTimeout(TIMEOUT_MS);
            // Otherwise create() downloads every browser Playwright supports. `make ui-install` gets the one we use.
            Playwright playwright = Playwright.create(
                    new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
            Browser browser = playwright
                    .chromium()
                    .launch(new BrowserType.LaunchOptions()
                            .setHeadless(!Boolean.getBoolean("ui.headed"))
                            .setSlowMo(Integer.getInteger("ui.slowMo", 0)));
            return new SharedBrowser(playwright, browser);
        }

        @Override
        public void close() {
            playwright.close();
        }
    }

    private record TestBrowser(BrowserContext context, Page page, List<String> pageErrors) {}

    @Override
    public void beforeEach(ExtensionContext test) {
        Browser browser = test.getRoot()
                .getStore(NAMESPACE)
                .getOrComputeIfAbsent(SharedBrowser.class, key -> SharedBrowser.launch(), SharedBrowser.class)
                .browser();
        String port =
                SpringExtension.getApplicationContext(test).getEnvironment().getRequiredProperty("local.server.port");

        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setBaseURL("http://localhost:" + port)
                .setViewportSize(1280, 900)
                .setLocale("en-GB")
                .setTimezoneId("UTC")
                .setReducedMotion(ReducedMotion.REDUCE));
        context.setDefaultTimeout(TIMEOUT_MS);
        // Fonts, analytics and Cloudflare: the page must not depend on them, nor the suite on the network.
        context.route(url -> !"localhost".equals(URI.create(url).getHost()), route -> route.abort());
        context.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));

        Page page = context.newPage();
        List<String> pageErrors = new CopyOnWriteArrayList<>();
        page.onPageError(pageErrors::add);
        test.getStore(NAMESPACE).put(TestBrowser.class, new TestBrowser(context, page, pageErrors));
    }

    @Override
    public void afterEach(ExtensionContext test) {
        TestBrowser browser = test.getStore(NAMESPACE).remove(TestBrowser.class, TestBrowser.class);
        if (browser == null) {
            return;
        }
        boolean scriptFailed = !browser.pageErrors().isEmpty();
        try {
            if (scriptFailed || test.getExecutionException().isPresent()) {
                saveArtifacts(test, browser);
            }
        } finally {
            browser.context().close();
        }
        if (scriptFailed && test.getExecutionException().isEmpty()) {
            throw new AssertionError("Uncaught script errors: " + browser.pageErrors());
        }
    }

    private static void saveArtifacts(ExtensionContext test, TestBrowser browser) {
        Path directory =
                Path.of("target", "playwright", test.getRequiredTestClass().getSimpleName());
        String name = test.getRequiredTestMethod().getName();
        browser.page()
                .screenshot(new Page.ScreenshotOptions()
                        .setPath(directory.resolve(name + ".png"))
                        .setFullPage(true));
        browser.context().tracing().stop(new Tracing.StopOptions().setPath(directory.resolve(name + ".zip")));
    }

    @Override
    public boolean supportsParameter(ParameterContext parameter, ExtensionContext test) {
        return parameter.getParameter().getType() == Page.class;
    }

    @Override
    public Object resolveParameter(ParameterContext parameter, ExtensionContext test) {
        return test.getStore(NAMESPACE)
                .get(TestBrowser.class, TestBrowser.class)
                .page();
    }
}
