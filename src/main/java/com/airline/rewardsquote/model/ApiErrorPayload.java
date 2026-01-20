package com.airline.rewardsquote.model;


import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record ApiErrorPayload(
	    @JsonProperty("error") String error,
	    @JsonProperty("message") String message,
	    @JsonProperty("timestamp") String timestamp
	) {}
