"""从 V1__init_schema.sql 生成 MyBatis-Plus 实体类与 Mapper（一次性生成，之后手工维护，见 AGENTS.md 第 2 节）。

用法：python3 server/tools/gen_entities.py server/src/main/resources/db/migration/V1__init_schema.sql server/src/main/java
"""
import re
import sys
from pathlib import Path

PACKAGES = {
    "member": "member", "member_wechat": "member", "member_audit_log": "member",
    "sys_user": "system", "sys_role": "system", "sys_menu": "system", "sys_permission": "system",
    "sys_menu_permission": "system", "sys_role_menu": "system", "sys_role_permission": "system",
    "sys_user_role": "system", "sys_operation_log": "system",
    "refresh_token": "auth",
    "category": "site", "upload_file": "site", "site_setting": "site",
    "article": "article", "article_like": "article", "article_favorite": "article",
    "photo": "photo",
    "event": "event", "event_registration": "event", "event_photo": "event", "event_article": "event",
    "guestbook_post": "interaction", "comment": "interaction",
    "sensitive_word": "moderation",
    "notification": "notify", "notification_read": "notify", "notification_delivery": "notify",
    "wechat_event": "wechat",
}

# 生成列由数据库计算，应用不读不写，实体里不出现
SKIP_COLUMNS = {("member", "email_verified_key")}

FILL = {
    "create_user": "FieldFill.INSERT", "create_time": "FieldFill.INSERT",
    "update_user": "FieldFill.INSERT_UPDATE", "update_time": "FieldFill.INSERT_UPDATE",
}


def java_type(sql_type, size):
    t = sql_type.upper()
    if t == "BIGINT":
        return "Long"
    if t in ("INT", "SMALLINT"):
        return "Integer"
    if t == "TINYINT":
        return "Boolean" if size == "1" else "Integer"
    if t in ("VARCHAR", "CHAR", "TEXT", "MEDIUMTEXT", "JSON"):
        return "String"
    if t == "DATETIME":
        return "LocalDateTime"
    if t == "DATE":
        return "LocalDate"
    raise ValueError(f"unknown type {sql_type}")


def camel(name, upper_first=False):
    parts = name.split("_")
    s = parts[0] + "".join(p[:1].upper() + p[1:] for p in parts[1:])
    return s[:1].upper() + s[1:] if upper_first else s


def parse(sql):
    tables = []
    for m in re.finditer(r"CREATE TABLE (\w+) \((.*?)\n\) ENGINE.*?COMMENT = '([^']*)';", sql, re.S):
        name, body, table_comment = m.group(1), m.group(2), m.group(3)
        defs = []
        for line in body.split("\n"):
            if re.match(r"^    [a-z_]+\s+[A-Z]", line):
                defs.append(line.strip())
            elif defs and line.startswith("      "):
                defs[-1] += " " + line.strip()
        cols = []
        has_auto_id = False
        for d in defs:
            if re.match(r"^(PRIMARY|UNIQUE|KEY)\b", d):
                continue
            cm = re.match(r"^([a-z_]+)\s+([A-Z]+)(?:\((\d+)(?:,\d+)?\))?", d)
            col, typ, size = cm.group(1), cm.group(2), cm.group(3)
            if (name, col) in SKIP_COLUMNS:
                continue
            comment = re.search(r"COMMENT '([^']*)'", d)
            if col == "id" and "AUTO_INCREMENT" in d:
                has_auto_id = True
            cols.append((col, java_type(typ, size), comment.group(1) if comment else "", typ.upper()))
        tables.append((name, table_comment, cols, has_auto_id))
    return tables


def gen_entity(table, table_comment, cols, has_auto_id):
    pkg = PACKAGES[table]
    cls = camel(table, True)
    imports = {"com.baomidou.mybatisplus.annotation.TableName", "lombok.Getter", "lombok.Setter"}
    types = {c[1] for c in cols}
    if "LocalDateTime" in types:
        imports.add("java.time.LocalDateTime")
    if "LocalDate" in types:
        imports.add("java.time.LocalDate")
    if has_auto_id:
        imports.update({"com.baomidou.mybatisplus.annotation.TableId", "com.baomidou.mybatisplus.annotation.IdType"})
    if any(c[0] in FILL for c in cols):
        imports.update({"com.baomidou.mybatisplus.annotation.TableField", "com.baomidou.mybatisplus.annotation.FieldFill"})
    java_imports = sorted(i for i in imports if i.startswith("java."))
    other_imports = sorted(i for i in imports if not i.startswith("java.") and not i.startswith("lombok."))
    lombok_imports = sorted(i for i in imports if i.startswith("lombok."))

    out = [f"package org.sgaa.{pkg}.entity;", ""]
    out += [f"import {i};" for i in java_imports]
    if java_imports:
        out.append("")
    out += [f"import {i};" for i in other_imports]
    out.append("")
    out += [f"import {i};" for i in lombok_imports]
    out += ["", "/**", f" * {table_comment}（表 {table}）。", " *",
            " * <p>由 V1__init_schema.sql 生成，字段与表一一对应；表结构变更时同步修改本类。"]
    if table == "member":
        out.append(" * 生成列 email_verified_key 由数据库计算，不在实体中。")
    if not has_auto_id:
        out.append(" * 本表为联合主键，MyBatis-Plus 的 xxxById 方法不可用，按条件构造器增删查。")
    out += [" * 用 @Getter/@Setter 而不是 @Data，避免 toString 输出密码哈希等字段（lombok.config）。",
            " */", "@Getter", "@Setter", f'@TableName("{table}")', f"public class {cls} {{", ""]
    for col, jt, comment, _ in cols:
        if comment:
            out.append(f"    /** {comment} */")
        if col == "id" and has_auto_id:
            out.append("    @TableId(type = IdType.AUTO)")
        if col in FILL:
            out.append(f"    @TableField(fill = {FILL[col]})")
        out.append(f"    private {jt} {camel(col)};")
        out.append("")
    out[-1:] = ["}", ""]
    return pkg, cls, "\n".join(out)


def gen_mapper(pkg, cls, table_comment):
    return "\n".join([
        f"package org.sgaa.{pkg}.mapper;", "",
        f"import org.sgaa.{pkg}.entity.{cls};", "",
        "import com.baomidou.mybatisplus.core.mapper.BaseMapper;", "",
        f"/** {table_comment}。由 SgaaApplication 上的 @MapperScan 注册。 */",
        f"public interface {cls}Mapper extends BaseMapper<{cls}> {{",
        "}", ""])


def main():
    sql = Path(sys.argv[1]).read_text(encoding="utf-8")
    root = Path(sys.argv[2])
    tables = parse(sql)
    assert len(tables) == 31, len(tables)
    missing = {t[0] for t in tables} ^ set(PACKAGES)
    assert not missing, missing
    for table, comment, cols, auto_id in tables:
        short = comment.split("：")[0].split("（")[0].split("；")[0]
        pkg, cls, src = gen_entity(table, short, cols, auto_id)
        d = root / "org" / "sgaa" / pkg
        (d / "entity").mkdir(parents=True, exist_ok=True)
        (d / "mapper").mkdir(parents=True, exist_ok=True)
        (d / "entity" / f"{cls}.java").write_text(src, encoding="utf-8")
        (d / "mapper" / f"{cls}Mapper.java").write_text(gen_mapper(pkg, cls, short), encoding="utf-8")
        print(f"{table:24s} -> {pkg}.{cls} ({len(cols)} cols)")


if __name__ == "__main__":
    main()
