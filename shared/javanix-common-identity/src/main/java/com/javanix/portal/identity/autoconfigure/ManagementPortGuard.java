package com.javanix.portal.identity.autoconfigure;

/**
 * Fails startup when the actuator would share the app port, which is the one behind the Ingress. The image runs with
 * AOT (the only prod-only switch), where the management chain is compiled in for a separate port, so an unset port
 * there is a misconfiguration; bootRun and tests leave both unset and are not checked.
 */
class ManagementPortGuard {

    ManagementPortGuard(Integer managementPort, int serverPort, boolean aot) {
        if (managementPort == null && aot) {
            throw new IllegalStateException("management.server.port must be set when running the image");
        }
        if (managementPort != null && managementPort != 0 && managementPort == serverPort) {
            throw new IllegalStateException("management.server.port must differ from server.port (" + serverPort
                    + "): the prometheus endpoint would be reachable through the Ingress");
        }
    }
}
