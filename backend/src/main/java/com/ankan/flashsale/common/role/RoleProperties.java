package com.ankan.flashsale.common.role;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

/** Binding to an enum makes a misspelled {@code APP_ROLE} stop startup instead of quietly running everything. */
@ConfigurationProperties("dropzone")
public record RoleProperties(Role role) {

    public RoleProperties {
        Assert.notNull(role, "APP_ROLE must be api, worker or all");
    }

    public enum Role {
        API,
        WORKER,
        ALL
    }
}
