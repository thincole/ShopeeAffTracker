package com.example.shopeeafftracker

import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test

class ShopeeApiTest {

    @Test
    fun testCookieStatusLogic() {
        // Test active cookie
        val activeCookie = "SPC_F=sOV3TiY3jvH2hAWa5EebmtRSG0X1ecN0; REC_T_ID=fa403c42-f061-11f0-a95b-0e7918bc0298; _hjSessionUser_868286=eyJpZCI6ImQ3YjIzZWRmLTVlNmEtNWI5Yy04ZjY2LWJjYTZkYzgwMDJkYSIsImNyZWF0ZWQiOjE3NjgyOTY0MDc0MjEsImV4aXN0aW5nIjp0cnVlfQ==; SPC_EC=-; SPC_U=1685927971; SPC_ST=5/nhrwNwEsZeU5T+aQ0S3zIvxeCxYpQlNP0cQpwHuOgCWUo9iwEB2d9yzlMg2JGiwg0F0WijNT0bxfJdXi3qsq1HQQ55c7E9kRtCzjBio3phZm2RkCUC1RIw26DhThvCO8l/Zosq0NVtUl/X92EpHWrokZ528McumRNM6w11ICPxc1a2cR+KFyj5c+aOTRHjuQfTtJ/mkHtlCTKl4OX0Cg==.AA8ACNj7o6x2x8Mlsuh2lur5VNqFtQwyrHptkhb3HZYQ; SPC_R_T_ID=9J4ptCBWRhH59GHdirVgVLzhM7EobqA8d/ciO4z3TS5XSGr6mLjI27d+zwN1nz/0EPUD+E+wb3U6L807F5bVYjjMcOUSetASrgSGuheey7kd9kirMji5TPWKzSv82643pGgGcdm88h2SzEShky54p4hCs7GzOgRy8Ub/r+ZQ8GA=; SPC_R_T_IV=TG4zTU8xQ1dvZXhUS2V6Yg==; SPC_T_ID=9J4ptCBWRhH59GHdirVgVLzhM7EobqA8d/ciO4z3TS5XSGr6mLjI27d+zwN1nz/0EPUD+E+wb3U6L807F5bVYjjMcOUSetASrgSGuheey7kd9kirMji5TPWKzSv82643pGgGcdm88h2SzEShky54p4hCs7GzOgRy8Ub/r+ZQ8GA=; SPC_R_T_IV=TG4zTU8xQ1dvZXhUS2V6Yg==; SPC_SI=u6KGagAAAABMVm1tUW9qQVfLTAUAAAAAODI2NjlqTEo=; language=en; SPC_RNBV=6073008; shopee_app_version=29627; shopee_rn_bundle_version=6073008; shopee_rn_version=1671807778"

        val client = OkHttpClient()
        val url = "https://affiliate.shopee.vn/api/v3/report/list?start_time=1794762000&end_time=1794848399&page_num=1&page_size=100"

        val req = Request.Builder().url(url).addHeader("Cookie", activeCookie).addHeader("User-Agent", "Mozilla/5.0").get().build()
        val resp = client.newCall(req).execute()
        val body = resp.body?.string() ?: ""

        val root = JsonParser.parseString(body).asJsonObject
        val code = if (root.has("code")) root.get("code").asInt else -1

        val status = if (code == 0) "Thành công" else "Die Cookie"

        println("HTTP Response Code: ${resp.code} | Shopee Code: $code -> Final Status: '$status'")
        assert(code == 30002 || code == 0)
    }
}
