package cl.duoc.forousuarios.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public class PasswordUtf8Validator implements ConstraintValidator<PasswordUtf8, String> {
    private static final Pattern UPPER = Pattern.compile("[A-ZÁÉÍÓÚÑ]");
    private static final Pattern LOWER = Pattern.compile("[a-záéíóúñ]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern SYMBOL = Pattern.compile("[^\\p{L}\\p{N}\\s]");
    private static final Pattern SPACE = Pattern.compile("[\\s\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000\ufeff]");
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) return true; // @NotBlank informa el valor ausente.
        int bytes = value.getBytes(StandardCharsets.UTF_8).length;
        return value.length() >= 8 && value.length() <= 64 && bytes <= 72
                && UPPER.matcher(value).find() && LOWER.matcher(value).find()
                && DIGIT.matcher(value).find() && SYMBOL.matcher(value).find()
                && !SPACE.matcher(value).find();
    }
}
