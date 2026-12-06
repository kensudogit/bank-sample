package com.example.bank.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 監査ログの利用者 IP：X-Forwarded-For の左側（ブラウザが付けられる値）を信用しない。 */
class ClientIpTest {
    private static final String KONG = "10.0.0.9";

    @Test
    void rightMostUntrustedHopIsTheClient() {
        // Railway のエッジ（100.64/10）→ Next.js（10/8）→ Kong と付け足された経路
        assertEquals("203.0.113.7", ClientIp.resolve("203.0.113.7, 100.64.1.2, 10.0.0.5", KONG));
        assertEquals("2001:db8::1", ClientIp.resolve("2001:db8::1, fd00::5", KONG));
    }

    @Test
    void spoofedLeftEntriesAreIgnored() {
        // ブラウザが X-Forwarded-For: 1.2.3.4 を付けても、プロキシが追記した実際の接続元が使われる
        assertEquals("198.51.100.20", ClientIp.resolve("1.2.3.4, 198.51.100.20, 172.18.0.4", KONG));
        // 社内アドレスを名乗っても、その右の実際の接続元が使われる
        assertEquals("198.51.100.20", ClientIp.resolve("10.9.9.9, 198.51.100.20", KONG));
        // IP でない値（ホスト名・ゴミ）は DNS を引かずに信用しない
        assertEquals("172.18.0.4", ClientIp.resolve("evil.example.com, 172.18.0.4", KONG));
        assertEquals(KONG, ClientIp.resolve("not-an-ip", KONG));
    }

    @Test
    void headerIsIgnoredWhenTheDirectPeerIsNotAProxy() {
        // Kong を経ずに直接届いた要求（ゲートウェイの確認で通常は 403）は、ヘッダーを信用しない
        assertEquals("203.0.113.50", ClientIp.resolve("10.0.0.1", "203.0.113.50"));
        assertNull(ClientIp.resolve("10.0.0.1", null));
    }

    @Test
    void allInternalHopsUseTheLeftMostAndMissingHeaderUsesThePeer() {
        // ローカルの docker compose（ホスト → nginx → Next.js → Kong はすべて社内アドレス）
        assertEquals("172.18.0.1", ClientIp.resolve("172.18.0.1, 172.18.0.6", KONG));
        assertEquals(KONG, ClientIp.resolve(null, KONG));
        assertEquals(KONG, ClientIp.resolve("  ", KONG));
    }

    @Test
    void trustedRangesMatchKongTrustedIps() {
        for (String trusted : new String[]{"10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1", "100.64.0.1",
                "100.127.255.255", "127.0.0.1", "::1", "fc00::1", "fdff::1", "169.254.1.1"}) {
            assertTrue(ClientIp.isTrustedProxy(trusted), trusted);
        }
        for (String untrusted : new String[]{"172.32.0.1", "100.128.0.1", "8.8.8.8", "2001:db8::1", "", "localhost"}) {
            assertFalse(ClientIp.isTrustedProxy(untrusted), untrusted);
        }
    }

    @Test
    void auditNoteKeepsTheRawChainSoInternalSpoofingStaysVisible() {
        // 社内から使う利用者が左に偽の IP を書くと resolve はそれを採用してしまう（判定では見分けられない）
        String forged = "203.0.113.99, 172.18.0.1, 172.18.0.6";
        assertEquals("203.0.113.99", ClientIp.resolve(forged, KONG));
        // その代わり、受け取った経路の全体と直接の接続元が監査ログに残る
        assertEquals("xff=[203.0.113.99, 172.18.0.1, 172.18.0.6] peer=" + KONG, ClientIp.auditNote(forged, KONG));
    }

    @Test
    void auditNoteIsOmittedWithoutHeaderAndSanitizesTheValue() {
        assertNull(ClientIp.auditNote(null, KONG));
        assertNull(ClientIp.auditNote("  ", KONG));
        // 改行などの制御文字で監査ログの表示を崩させない
        String sanitized = ClientIp.auditNote("1.2.3.4\r\nFAKE, 10.0.0.5", KONG);
        assertFalse(sanitized.contains("\r") || sanitized.contains("\n"), sanitized);
        assertTrue(sanitized.startsWith("xff=[1.2.3.4  FAKE, 10.0.0.5]"), sanitized);
        // 長い値は切り詰める（detail 列は 400 文字）
        String note = ClientIp.auditNote(String.join(", ", java.util.Collections.nCopies(100, "10.0.0.1")), KONG);
        assertTrue(note.length() <= ClientIp.MAX_CHAIN + 30, note);
        assertTrue(note.contains("...]"), note);
    }
}
