// SPDX-License-Identifier: GPL-3.0-only
// Adapted from NuvioMobile 6ae0851. See NUVIO.md.
package com.nuvio.app.features.trailer

data class TrailerPlaybackSource(
    val videoUrl: String,
    val audioUrl: String? = null,
)
