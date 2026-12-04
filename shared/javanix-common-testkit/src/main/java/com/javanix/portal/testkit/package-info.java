/**
 * Test support of the portal apps ({@code javanix-common-testkit}), for test scope only: the OIDC provider stub, the
 * Postgres container, the MockMvc request DSL, the parallel runner and the common ArchUnit rules. Nothing here depends
 * on an app: the app adds its own user fixtures on top (see {@link com.javanix.portal.testkit.Api.SessionCarrier}).
 */
package com.javanix.portal.testkit;
