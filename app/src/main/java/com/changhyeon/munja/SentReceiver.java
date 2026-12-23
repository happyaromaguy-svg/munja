package com.changhyeon.munja;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class SentReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        int id = intent.getIntExtra("id", -1);
        JobStore.Job j = JobStore.get(c, id);
        if (j == null) return;
        if (getResultCode() == Activity.RESULT_OK) {
            if (!JobStore.SENT.equals(j.status) && !JobStore.FAILED.equals(j.status)) {
                JobStore.setStatus(c, id, JobStore.SENT);
                JobStore.notify(c, "문자 보냈어요", JobStore.label(j));
            }
        } else if (!JobStore.FAILED.equals(j.status)) {
            JobStore.setStatus(c, id, JobStore.FAILED);
            JobStore.notify(c, "문자 보내기 실패", JobStore.label(j) + " — 신호나 번호를 확인해 주세요");
        }
    }
}
