package com.ankan.flashsale.common.role;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

/** Marks a Kafka consumer or scheduled job that exists only when {@code APP_ROLE} is {@code worker} or {@code all}. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnExpression("'${dropzone.role}'.toLowerCase() != 'api'")
public @interface WorkerOnly {
}
