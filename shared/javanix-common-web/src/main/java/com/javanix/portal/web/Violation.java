package com.javanix.portal.web;

/** One entry of the problem's {@code errors[]}. */
public record Violation(String field, String message) {
}
