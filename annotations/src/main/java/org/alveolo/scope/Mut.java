package org.alveolo.scope;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a storage location or array level that may be mutated.
 *
 * <p>On a parameter, local variable, or field declaration this permits writes
 * to the named binding. On an array dimension this permits writes to that array
 * level.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({
    ElementType.TYPE_USE,
    ElementType.PARAMETER,
    ElementType.LOCAL_VARIABLE,
    ElementType.FIELD,
    ElementType.METHOD
})
public @interface Mut {}
