package com.ligitabl.app.usecase.prediction.roundopeningswap;

import java.util.List;

import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;

public record RoundOpeningSwapCommand(List<SwapCommand> swaps) {}
