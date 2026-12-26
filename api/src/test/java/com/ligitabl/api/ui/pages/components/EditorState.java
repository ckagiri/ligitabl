package com.ligitabl.api.ui.pages.components;

import static org.assertj.core.api.Assertions.assertThat;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class EditorState {

    private final Locator editor;

    /** Compares every flag at once, so a change to one nobody asked about still fails. */
    public void assertFlags(EditorFlags.EditorFlagsBuilder expected) {
        assertThat(flags()).isEqualTo(expected.build());
    }

    private EditorFlags flags() {
        return EditorFlags.builder()
                .accessMode(editor.getAttribute("data-access-mode"))
                .roundOpen(flag("round-open"))
                .canSwap(flag("can-swap"))
                .canInteract(flag("can-interact"))
                .initialPrediction(flag("is-initial-prediction"))
                .openingRound(flag("is-opening-round"))
                .preSeasonRegistration(flag("is-pre-season-registration"))
                .lastRound(flag("is-last-round"))
                .build();
    }

    private boolean flag(String name) {
        String value = editor.getAttribute("data-" + name);
        if (!"true".equals(value) && !"false".equals(value)) {
            throw new AssertionError("data-" + name + " is " + value);
        }
        return Boolean.parseBoolean(value);
    }
}
