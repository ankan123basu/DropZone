package com.ankan.flashsale.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dropzone.dev-data")
public record DevDataProperties(Account admin, Account user) {

    public record Account(String email, String password) {

        @Override
        public String toString() {
            return "Account[email=" + email + ", password=***]";
        }
    }
}
