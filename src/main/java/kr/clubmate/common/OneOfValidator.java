package kr.clubmate.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Set;

/** @OneOf 의 실제 검사: 값이 허용 목록에 있는지 확인합니다. */
public class OneOfValidator implements ConstraintValidator<OneOf, String> {
    private Set<String> allowed;
    @Override public void initialize(OneOf annotation) { allowed = Set.of(annotation.value()); }
    @Override public boolean isValid(String value, ConstraintValidatorContext context) { return value == null || allowed.contains(value); }
}
