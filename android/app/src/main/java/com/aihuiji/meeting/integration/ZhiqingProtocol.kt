package com.aihuiji.meeting.integration

/**
 * Wire contract for 联想智擎 managed config (IPC v1).
 * Result codes and field names match docs/ai-huiji-android-integration.md exactly.
 * Never log credentials or profile secrets.
 */
object ZhiqingProtocol {
    const val VERSION = 1
    const val MAX_REQUEST_BYTES = 16 * 1024
    const val CALLER_PACKAGE = "com.zyd.player"
    const val PROVISION_SOURCE = "zhiqing_managed"

    object Op {
        const val SET = "set"
        const val CLEAR = "clear"
    }

    object Code {
        const val APPLIED = "applied"
        const val ALREADY_APPLIED = "already_applied"
        const val STALE = "stale"
        const val SCOPE_MISMATCH = "scope_mismatch"
        const val UNSUPPORTED_PROTOCOL = "unsupported_protocol"
        const val INVALID_CONFIG = "invalid_config"
        const val STORAGE_ERROR = "storage_error"
    }

    object State {
        const val MANAGED = "managed"
        const val UNMANAGED = "unmanaged"
    }

    object Kind {
        const val PUBLIC_CLOUD = "public_cloud"
        const val PRIVATE_CLOUD = "private_cloud"
    }

    object Provider {
        const val TENCENT = "tencent"
        const val SCH900S1 = "sch900s1"
    }
}
