package com.javanix.portal.testkit.sample.bad;

import com.javanix.portal.testkit.sample.good.Circle;

public class DependsOnFeature {

    Object circle() {
        return new Circle(1);
    }
}
