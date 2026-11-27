package com.datingapp.common.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects the signed-in admin's id (the admin token subject) into a controller parameter of type
 * {@link java.util.UUID}. Only meaningful under {@code /api/v1/admin/**}, where only admin tokens are accepted.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CurrentAdminId {
}
