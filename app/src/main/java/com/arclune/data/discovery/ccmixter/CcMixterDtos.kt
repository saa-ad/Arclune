package com.arclune.data.discovery.ccmixter

import com.google.gson.annotations.SerializedName

data class CcMixterUpload(
    @SerializedName("upload_id") val uploadId: Long? = null,
    @SerializedName("upload_name") val uploadName: String? = null,
    @SerializedName("upload_extra") val uploadExtra: CcMixterUploadExtra? = null,
    @SerializedName("user_name") val userName: String? = null,
    @SerializedName("user_real_name") val userRealName: String? = null,
    @SerializedName("licenseref_url") val licenseRefUrl: String? = null,
    @SerializedName("license_url") val licenseUrl: String? = null,
    @SerializedName("license_name") val licenseName: String? = null,
    @SerializedName("file_page_url") val filePageUrl: String? = null,
    @SerializedName("artist_page_url") val artistPageUrl: String? = null,
    @SerializedName("files") val files: List<CcMixterFile>? = null
)

data class CcMixterUploadExtra(
    /** Comma-separated usertags, e.g. "female_vocals,electronic,chill". */
    @SerializedName("usertags") val userTags: String? = null
)

data class CcMixterFile(
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("file_nicname") val fileNicname: String? = null,
    @SerializedName("file_format_info") val fileFormatInfo: CcMixterFileFormatInfo? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
    @SerializedName("file_rawsize") val fileRawSize: Long? = null
)

data class CcMixterFileFormatInfo(
    /** Duration as "M:SS", e.g. "4:54". */
    @SerializedName("ps") val ps: String? = null,
    @SerializedName("default-ext") val defaultExt: String? = null,
    @SerializedName("mime_type") val mimeType: String? = null
)