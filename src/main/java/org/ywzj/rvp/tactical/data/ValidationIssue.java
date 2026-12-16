package org.ywzj.rvp.tactical.data;

/**
 * 一条校验错误：来源文件、JSON Pointer 与原因。
 *
 * @param origin  文件来源（例如 {@code data/rvp_tactical/equipment/c4.json}），可为空
 * @param path    JSON Pointer，例如 {@code /components/0/on_ticks}；根节点为空串
 * @param message 原因
 */
public record ValidationIssue(String origin, String path, String message) {

    public String format() {
        StringBuilder sb = new StringBuilder();
        if (origin != null && !origin.isEmpty()) {
            sb.append(origin);
        }
        if (path != null && !path.isEmpty()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(path.startsWith("/") ? path : "/" + path);
        }
        if (sb.length() > 0) {
            sb.append(": ");
        }
        sb.append(message);
        return sb.toString();
    }
}
