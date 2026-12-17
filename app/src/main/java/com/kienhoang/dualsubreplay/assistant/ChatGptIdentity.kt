package com.kienhoang.dualsubreplay.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

/** Only the issuer's fixed JWKS endpoint may supply keys, never an address from a token header. */
internal object ChatGptIdentity {
    const val JWKS = "$CHATGPT_ISSUER/.well-known/jwks.json"
    private val decoder = Base64.getUrlDecoder()

    fun verify(
        token: String,
        jwks: JSONObject,
        client: String,
        nonce: String,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
    ): String {
        val parts = token.split('.')
        require(parts.size == 3)
        val header = JSONObject(String(decoder.decode(parts[0]), Charsets.UTF_8))
        require(header.getString("alg") == "RS256" && !header.has("crit"))
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initVerify(publicKey(jwks.getJSONArray("keys"), header.getString("kid")))
        signature.update((parts[0] + "." + parts[1]).toByteArray(Charsets.US_ASCII))
        require(signature.verify(decoder.decode(parts[2])))
        val claims = JSONObject(String(decoder.decode(parts[1]), Charsets.UTF_8))
        require(claims.getString("iss") == CHATGPT_ISSUER)
        require(claims.getString("nonce") == nonce)
        require(claims.getLong("exp") > nowSeconds)
        require(claims.optLong("nbf", 0L) <= nowSeconds)
        val audience = claims.get("aud")
        if (audience is JSONArray) {
            require((0 until audience.length()).any { audience.getString(it) == client })
            if (audience.length() > 1) require(claims.getString("azp") == client)
        } else {
            require(audience == client)
        }
        if (claims.has("azp")) require(claims.getString("azp") == client)
        return (claims.get("sub") as String).also { require(it.isNotBlank()) }
    }

    private fun publicKey(
        keys: JSONArray,
        kid: String,
    ): java.security.PublicKey {
        require(kid.isNotBlank())
        val key = (0 until keys.length()).map(keys::getJSONObject).single { it.optString("kid") == kid }
        require(key.getString("kty") == "RSA")
        require(key.optString("alg", "RS256") == "RS256" && key.optString("use", "sig") == "sig")
        val modulus = BigInteger(1, decoder.decode(key.getString("n")))
        val exponent = BigInteger(1, decoder.decode(key.getString("e")))
        require(modulus.bitLength() >= 2048)
        return KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
    }
}
