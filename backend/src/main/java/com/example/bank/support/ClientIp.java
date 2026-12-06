package com.example.bank.support;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * 監査ログに残す利用者の IP を X-Forwarded-For から決める。
 * <p>
 * X-Forwarded-For は経路上のプロキシ（Railway のエッジ・nginx・Next.js・Kong）が右に追記していくが、
 * 左側の値はブラウザが自由に付けられる。そこで右から順に、信頼できるプロキシ（社内のプライベートアドレス）を
 * 読み飛ばし、最初に現れた信頼できないアドレスを利用者とみなす（Kong の real_ip_recursive・KONG_TRUSTED_IPS と同じ考え方）。
 * 直接の接続元（remoteAddr）がプロキシでなければ、X-Forwarded-For は使わない。
 * <p>
 * 信頼する範囲は infra/terraform/railway の KONG_TRUSTED_IPS と同じ：10/8・172.16/12・192.168/16・100.64/10（Railway の内部網）・
 * ループバック・fc00::/7・リンクローカル。
 */
public final class ClientIp {
    private ClientIp() { }

    /**
     * @param forwardedFor X-Forwarded-For ヘッダーの値（null 可）
     * @param remoteAddr   直接の接続元
     * @return 利用者の IP（決められなければ remoteAddr）
     */
    public static String resolve(String forwardedFor, String remoteAddr) {
        if (forwardedFor == null || forwardedFor.trim().isEmpty() || !isTrustedProxy(remoteAddr)) return remoteAddr;
        String[] hops = forwardedFor.split(",");
        String leftmostTrusted = null;
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            InetAddress address = parseLiteral(hop);
            // IP の形をしていない値はプロキシが付けたものではない（偽装）。それより左は信用しない
            if (address == null) return leftmostTrusted != null ? leftmostTrusted : remoteAddr;
            if (!isTrusted(address)) return hop;
            leftmostTrusted = hop;
        }
        // 全部が社内のアドレス（社内から直接使っている）：最も左のものが利用者
        return leftmostTrusted != null ? leftmostTrusted : remoteAddr;
    }

    /** 監査ログに残す X-Forwarded-For の最大文字数（detail 列は 400 文字） */
    static final int MAX_CHAIN = 150;

    /**
     * 監査ログの detail に添える経路の記録（例 {@code xff=[1.2.3.4, 172.18.0.1] peer=10.0.0.9}）。
     * <p>
     * 本当の利用者が社内のアドレスから使っている場合、経路上のプロキシがすべて「信頼できる」側になるため、
     * ブラウザが X-Forwarded-For の左に書いた値と区別できず、{@link #resolve} はそれを利用者の IP とみなしてしまう。
     * 判定では見分けられないので、受け取った X-Forwarded-For の全体と直接の接続元をそのまま残し、
     * 後から調べるときに偽装を見つけられるようにする。
     *
     * @param forwardedFor X-Forwarded-For ヘッダーの値（null 可）
     * @param remoteAddr   直接の接続元
     * @return 添える文字列。X-Forwarded-For がなければ null
     */
    public static String auditNote(String forwardedFor, String remoteAddr) {
        if (forwardedFor == null || forwardedFor.trim().isEmpty()) return null;
        // 制御文字（改行など）は監査ログの表示を崩すので空白にする。長すぎる値は切り詰める
        String chain = forwardedFor.replaceAll("\\p{Cntrl}", " ").trim();
        if (chain.length() > MAX_CHAIN) chain = chain.substring(0, MAX_CHAIN) + "...";
        return "xff=[" + chain + "] peer=" + remoteAddr;
    }

    /** @return 直接の接続元が、X-Forwarded-For を付け足す社内のプロキシなら true */
    static boolean isTrustedProxy(String remoteAddr) {
        InetAddress address = parseLiteral(remoteAddr == null ? null : remoteAddr.trim());
        return address != null && isTrusted(address);
    }

    private static boolean isTrusted(InetAddress a) {
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        byte[] b = a.getAddress();
        if (b.length == 4) {
            // 100.64.0.0/10（キャリアグレード NAT。Railway の内部網）
            return (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64;
        }
        // fc00::/7（IPv6 のユニークローカル。Railway の内部網）
        return (b[0] & 0xfe) == 0xfc;
    }

    /**
     * IP アドレスの文字列だけを解釈する（ホスト名は DNS を引かずに null）。
     * InetAddress.getByName はホスト名を渡すと名前解決するため、先に文字の種類で IP の形に限る。
     */
    static InetAddress parseLiteral(String s) {
        if (s == null || s.isEmpty() || s.length() > 45) return null;
        boolean ipv4 = s.matches("^(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])(\\.(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])){3}$");
        boolean ipv6 = s.indexOf(':') >= 0 && s.matches("^[0-9A-Fa-f:.]+$");
        if (!ipv4 && !ipv6) return null;
        try {
            return InetAddress.getByName(s);
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
