package com.ligitabl.api.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;

import lombok.RequiredArgsConstructor;

/** What the app renders instead of a page it refuses to show. */
@RequiredArgsConstructor
public class ErrorPage {

    private final Page page;
    private final Response response;

    public void assertShowing(int status, String message) {
        if (response.status() != status) {
            throw new AssertionError("Expected status " + status + " but got " + response.status());
        }
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(message)))
                .isVisible();
    }
}
