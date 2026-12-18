// 认证申请与密码的格式规则，与后端一致（server：member.rule.MemberProfileRules、auth.rule.CredentialRules）。
// 前端校验只为及时提示，后端会再校验一遍。

const PHONE = /^1[3-9]\d{9}$/
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const STUDENT_NO = /^[A-Za-z0-9]{1,20}$/
const USERNAME = /^[A-Za-z][A-Za-z0-9_]{3,31}$/

const len = (s: string) => [...s.trim()].length

export const currentYear = () => new Date().getFullYear()

export function checkRealName(v: string): string | true {
  return len(v) >= 2 && len(v) <= 20 ? true : '姓名为 2–20 个字'
}

export function checkGradYear(v: string | number | null): string | true {
  const year = Number(v)
  const max = currentYear() + 4
  return Number.isInteger(year) && year >= 1950 && year <= max ? true : `毕业年份应在 1950–${max} 之间`
}

export function checkMajor(v: string): string | true {
  if (!len(v)) return '请填写院系专业'
  return len(v) <= 64 ? true : '院系专业最多 64 个字'
}

export function checkNickname(v: string): string | true {
  if (!len(v)) return '请填写昵称'
  return len(v) <= 32 ? true : '昵称最多 32 个字'
}

export function checkBio(v: string): string | true {
  return len(v) <= 500 ? true : '个人简介最多 500 个字'
}

export function checkStudentNo(v: string): string | true {
  return !v.trim() || STUDENT_NO.test(v.trim()) ? true : '学号为 1–20 位字母或数字'
}

/** 邮箱必填，要用验证码验证（docs/database.md 第 7 节 2026-12-14） */
export function checkEmail(v: string): string | true {
  if (!v.trim()) return '请填写邮箱'
  if (len(v) > 128) return '邮箱最多 128 个字符'
  return EMAIL.test(v.trim()) ? true : '请输入有效的邮箱地址'
}

/** 手机号选填，只作联系方式；填了的必须格式正确 */
export function checkPhone(v: string): string | true {
  return !v.trim() || PHONE.test(v.trim()) ? true : '请输入 11 位中国大陆手机号'
}

export function checkEmailCode(v: string): string | true {
  return /^\d{6}$/.test(v.trim()) ? true : '请输入邮箱收到的 6 位验证码'
}

/** 忽略首尾空白与大小写：Name@Example.com 与 name@example.com 是同一个邮箱（与后端 EmailCodeRules 一致） */
export function sameEmail(a: string | null | undefined, b: string | null | undefined): boolean {
  return a != null && b != null && a.trim().toLowerCase() === b.trim().toLowerCase()
}

export function checkUsername(v: string): string | true {
  return USERNAME.test(v.trim()) ? true : '登录名以字母开头，4–32 位字母、数字或下划线'
}

export function checkPassword(v: string, username = ''): string | true {
  if (v.length < 8 || v.length > 64) return '密码长度为 8–64 位'
  if (/\s/.test(v)) return '密码不能包含空格'
  if (!/[A-Za-z]/.test(v) || !/[0-9]/.test(v)) return '密码至少包含一个字母和一个数字'
  if (username && v.toLowerCase() === username.trim().toLowerCase()) return '密码不能与登录名相同'
  return true
}
