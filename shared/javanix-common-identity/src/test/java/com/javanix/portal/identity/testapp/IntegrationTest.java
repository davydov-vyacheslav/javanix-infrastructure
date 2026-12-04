package com.javanix.portal.identity.testapp;

import com.javanix.portal.testkit.PortalTestInfra;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/** The test app, the OIDC stub and MockMvc; no database. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(classes = TestApp.class)
@AutoConfigureMockMvc
@Import(PortalTestInfra.class)
public @interface IntegrationTest {
}
