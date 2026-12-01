package com.lingguang.toolkit.core.compat

/**
 * Thrown when a file operation cannot run because the all-files-access
 * grant is missing (v1.12.0). A subclass of [IllegalStateException] so
 * existing catch sites keep working — but the type lets the UI tell a
 * permission failure apart from any other failure and surface it with
 * a button to the grant flow, instead of failing silently or with a
 * generic "打包失败". The message always contains the marker
 * "未授予全部文件访问权限" ([DeviceCompat.AllFilesAccess.isPermissionError]
 * matches on it, so job-record error strings survive the round trip).
 */
class AllFilesAccessException(message: String) : IllegalStateException(message)
