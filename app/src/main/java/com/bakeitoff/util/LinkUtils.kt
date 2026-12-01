package com.bakeitoff.util

// Shared text from TikTok/Instagram often wraps the URL in a caption
// ("Olha essa receita! https://vm.tiktok.com/abc/"), so this pulls out just the link.
fun extractFirstUrl(text: String): String? = Regex("https?://\\S+").find(text)?.value
