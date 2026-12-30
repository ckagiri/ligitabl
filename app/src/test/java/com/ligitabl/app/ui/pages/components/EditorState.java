package com.ligitabl.app.ui.pages.components;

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

    public EditorFlags flags() {
        return EditorFlags.builder()
                .editMode(editor.getAttribute("data-edit-mode"))
                .roundOpen(flag("round-open"))
                .canInteract(flag("can-interact"))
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
