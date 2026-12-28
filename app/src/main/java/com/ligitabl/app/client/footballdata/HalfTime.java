package com.ligitabl.app.client.footballdata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HalfTime(Integer home, Integer away) {}
