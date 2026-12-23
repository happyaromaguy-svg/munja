package com.changhyeon.munja;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 매일 정해진 시각에 재주문 안내 대상을 확인해서 보냄 */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        try {
            CustomerStore.runDaily(c);
        } finally {
            CustomerStore.scheduleDaily(c); // 다음 날 다시
        }
    }
}
