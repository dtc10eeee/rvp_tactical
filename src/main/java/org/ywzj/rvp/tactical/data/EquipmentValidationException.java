package org.ywzj.rvp.tactical.data;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/** 内容包解析或校验失败；携带全部已收集的错误，不发布任何半份目录。 */
public final class EquipmentValidationException extends RuntimeException {

    private final List<ValidationIssue> issues;

    public EquipmentValidationException(List<ValidationIssue> issues) {
        super(join(issues));
        this.issues = List.copyOf(issues);
    }

    public static EquipmentValidationException single(@Nullable String origin, String path, String message) {
        return new EquipmentValidationException(List.of(new ValidationIssue(origin == null ? "" : origin, path, message)));
    }

    public List<ValidationIssue> issues() {
        return issues;
    }

    private static String join(List<ValidationIssue> issues) {
        StringBuilder sb = new StringBuilder();
        for (ValidationIssue issue : issues) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(issue.format());
        }
        return sb.toString();
    }
}
