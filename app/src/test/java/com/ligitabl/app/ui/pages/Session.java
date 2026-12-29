package com.ligitabl.app.ui.pages;

import java.util.Map;

import com.ligitabl.app.ui.testdata.UserBuilder;
import com.ligitabl.model.domain.identity.User;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;

import lombok.RequiredArgsConstructor;

/** Requests made with the browser's cookies but without its pages. */
@RequiredArgsConstructor
public class Session {

    private final APIRequestContext request;

    /**
     * Posts to the real login, so the next page load gets what a login triggers, such as clearing
     * the guest draft. An injected session would skip that.
     */
    public void loginAs(User user) {
        APIResponse response = request.post(
                "/auth/login",
                RequestOptions.create()
                        .setForm(FormData.create()
                                .set("email", user.getEmail().value())
                                .set("password", UserBuilder.PASSWORD))
                        .setMaxRedirects(0));
        if (response.status() != 302) {
            throw new AssertionError("Login failed with status " + response.status());
        }
    }

    /** Posts the real sign-up form, which leaves the new player signed in. */
    public void signUp(String email) {
        APIResponse response = request.post(
                "/auth/register",
                RequestOptions.create()
                        .setForm(FormData.create()
                                .set("email", email)
                                .set("displayName", "New Player")
                                .set("password", UserBuilder.PASSWORD)
                                .set("confirmPassword", UserBuilder.PASSWORD))
                        .setMaxRedirects(0));
        if (response.status() != 302) {
            throw new AssertionError("Sign-up failed with status " + response.status());
        }
    }

    /** A swap sent past the page, to check that the server refuses it too. */
    public APIResponse postSwap(String teamA, String teamB) {
        return request.post(
                "/seasonprediction/swap",
                RequestOptions.create().setData(Map.of("teamACode", teamA, "teamBCode", teamB)));
    }
}
