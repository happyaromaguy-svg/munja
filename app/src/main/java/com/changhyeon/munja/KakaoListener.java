package com.changhyeon.munja;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 카톡 알림을 보고 1:1 대화의 주문 메시지를 찾음.
 * 카카오톡 알림만 보고, 다른 앱 알림은 읽지 않음. 인터넷 권한이 없어서 어디로도 보내지 않음.
 */
public class KakaoListener extends NotificationListenerService {

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (!"com.kakao.talk".equals(sbn.getPackageName())) return;
            Notification n = sbn.getNotification();
            if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle e = n.extras;
            if (e == null) return;
            CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = e.getCharSequence(Notification.EXTRA_TEXT);
            CharSequence sub = e.getCharSequence(Notification.EXTRA_SUB_TEXT);
            CharSequence conv = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
            if (title == null || text == null) return;
            // 단톡방(방 이름이 따로 있는 알림)은 건너뜀
            if ((sub != null && sub.length() > 0) || (conv != null && conv.length() > 0
                    && !conv.toString().equals(title.toString()))) return;
            String t = text.toString();
            if (t.matches(".*\\d+개의 (새 )?메시지.*")) return;
            OrderSync.onKakao(this, title.toString().trim(), t, sbn.getPostTime());
        } catch (Exception ignored) { }
    }
}
