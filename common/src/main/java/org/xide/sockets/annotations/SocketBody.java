package org.xide.sockets.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds the whole request payload to a route method parameter, deserialized with Jackson.
 * Use it for DTO parameters; annotate individual fields with {@link SocketParam} when
 * only part of the payload is needed.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface SocketBody {

}
