package com.javanix.portal.testkit.sample.good;

public record Circle(double r) implements Shape {
    @Override
    public double area() {
        return Math.PI * r * r;
    }
}
