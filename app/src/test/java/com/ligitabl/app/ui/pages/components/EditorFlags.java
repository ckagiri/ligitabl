package com.ligitabl.app.ui.pages.components;

import lombok.Builder;

/** What the server told the page the player may do. Unset flags are false. */
@Builder
public record EditorFlags(String editMode, boolean roundOpen, boolean canInteract, boolean lastRound) {}
