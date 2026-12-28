package com.ligitabl.app.client.footballdata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HomeTeam(Long id, String name, String shortName, String tla, String crest) {}
