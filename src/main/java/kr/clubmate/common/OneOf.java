package kr.clubmate.common;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

/**
 * 정해진 값 중 하나만 허용하는 검사 어노테이션 (강의 9장 ConstraintValidator 활용).
 * 값이 없으면(null) 통과하고, 서비스에서 기본값을 씁니다. 필수 값이면 @NotNull 과 함께 씁니다.
 */
@Documented
@Constraint(validatedBy = OneOfValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface OneOf {
    String[] value();
    String message() default "허용되지 않은 값입니다.";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
