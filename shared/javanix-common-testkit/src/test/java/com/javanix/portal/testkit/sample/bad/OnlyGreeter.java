package com.javanix.portal.testkit.sample.bad;

public class OnlyGreeter implements Greeter {
    @Override
    public String greet() {
        return "hi";
    }
}
