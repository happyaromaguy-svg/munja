package com.changhyeon.munja;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_VOICE = 10;
    private static final int REQ_CONTACTS = 11;
    private static final int REQ_SMS = 12;
    private static final int REQ_NOTI = 13;

    static final String DEF_SHOP = "물 배달 기사";
    static final String DEF_COMING = "안녕하세요 {고객}, {상호}입니다.\n{시간} 물 배달 예정입니다.\n감사합니다.";
    static final String DEF_DONE = "안녕하세요 {고객}, {상호}입니다.\n주문하신 물 배달이 완료되었습니다.\n감사합니다.";
    static final String DEF_ABSENT = "안녕하세요 {고객}, {상호}입니다.\n방문드렸는데 안 계셔서 물을 문 앞에 두었습니다.\n감사합니다.";

    private EditText cmd, nameEt, phoneEt, textEt;
    private TextView sendTv;
    private Button reserveBtn;
    private LinearLayout listBox;
    private Long sendAt = null; // null = 지금 보내기
    private String pendingLookupName = null;

    private CustomersView customers;
    private View smsPage, custPage;
    private Button tabSms, tabCust;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tabs = new LinearLayout(this);
        tabSms = new Button(this);
        tabSms.setText("✉ 문자 보내기");
        tabCust = new Button(this);
        tabCust.setText("👥 고객 · 재주문 안내");
        tabs.addView(tabSms, new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(tabCust, new LinearLayout.LayoutParams(0, -2, 1));
        outer.addView(tabs);
        android.widget.FrameLayout pages = new android.widget.FrameLayout(this);
        outer.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        root.setPadding(p, p, p, dp(40));
        sv.addView(root);

        Button mic = new Button(this);
        mic.setText("🎤  말로 문자 예약하기");
        mic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        mic.setPadding(0, dp(18), 0, dp(18));
        mic.setOnClickListener(v -> startVoice());
        root.addView(mic);

        TextView ex = small("예) \"김철수 고객님한테 내일 오전 10시에 배달 간다고 보내줘\"\n"
                + "예) \"내일 아침 8시에 010-1234-5678로 오늘 배달 간다고 보내줘\"\n"
                + "예) \"박영희님한테 배달 완료했다고 보내줘\"");
        root.addView(ex);

        cmd = new EditText(this);
        cmd.setHint("또는 여기에 글로 써도 돼요");
        root.addView(cmd);
        Button analyze = new Button(this);
        analyze.setText("글로 쓴 내용 분석하기");
        analyze.setOnClickListener(v -> analyze(cmd.getText().toString()));
        root.addView(analyze);

        root.addView(title("① 받는 사람"));
        nameEt = new EditText(this);
        nameEt.setHint("이름 (예: 김철수)");
        root.addView(nameEt);
        LinearLayout prow = new LinearLayout(this);
        phoneEt = new EditText(this);
        phoneEt.setHint("전화번호");
        phoneEt.setInputType(InputType.TYPE_CLASS_PHONE);
        prow.addView(phoneEt, new LinearLayout.LayoutParams(0, -2, 1));
        Button find = new Button(this);
        find.setText("연락처에서 찾기");
        find.setOnClickListener(v -> lookupContact(nameEt.getText().toString().trim()));
        prow.addView(find);
        root.addView(prow);

        root.addView(title("② 문자 내용"));
        textEt = new EditText(this);
        textEt.setMinLines(4);
        textEt.setGravity(android.view.Gravity.TOP);
        root.addView(textEt);
        LinearLayout trow = new LinearLayout(this);
        trow.addView(tplButton("배달 예정", "coming"), new LinearLayout.LayoutParams(0, -2, 1));
        trow.addView(tplButton("배달 완료", "done"), new LinearLayout.LayoutParams(0, -2, 1));
        trow.addView(tplButton("부재 시", "absent"), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(trow);

        root.addView(title("③ 보낼 시간"));
        sendTv = new TextView(this);
        sendTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        sendTv.setTextColor(Color.BLACK);
        root.addView(sendTv);
        LinearLayout srow = new LinearLayout(this);
        Button now = new Button(this);
        now.setText("지금 보내기");
        now.setOnClickListener(v -> { sendAt = null; updateSend(); });
        srow.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        Button pick = new Button(this);
        pick.setText("시간 고르기");
        pick.setOnClickListener(v -> pickTime());
        srow.addView(pick, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(srow);

        reserveBtn = new Button(this);
        reserveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        reserveBtn.setPadding(0, dp(14), 0, dp(14));
        reserveBtn.setOnClickListener(v -> reserve());
        root.addView(reserveBtn);

        root.addView(title("예약 목록"));
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox);

        Button settings = new Button(this);
        settings.setText("설정 (상호명 · 문구 틀 바꾸기)");
        settings.setOnClickListener(v -> openSettings());
        root.addView(settings);

        smsPage = sv;
        customers = new CustomersView(this);
        custPage = customers.build();
        pages.addView(smsPage);
        pages.addView(custPage);
        tabSms.setOnClickListener(v -> showTab(false));
        tabCust.setOnClickListener(v -> showTab(true));
        showTab(false);

        setContentView(outer);
        updateSend();
        CustomerStore.scheduleDaily(this);

        if (!prefs().getBoolean("setupDone", false)) {
            askBasicPermissions();
            openSettings();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshList();
        if (customers != null) customers.refresh();
        // 앱을 열 때마다 새 문자 확인 (주문·거부 반영)
        if (OrderSync.canReadSms(this)) {
            new Thread(() -> {
                OrderSync.Result r = OrderSync.scanNew(this);
                if (r.ordersAdded + r.optOuts + r.newSuggest > 0) {
                    runOnUiThread(() -> {
                        if (customers != null) customers.refresh();
                        toast("새 문자 확인: 주문 " + r.ordersAdded + "건, 거부 " + r.optOuts
                                + "명, 새 손님 후보 " + r.newSuggest + "명");
                    });
                }
            }).start();
        }
    }

    private void showTab(boolean cust) {
        smsPage.setVisibility(cust ? View.GONE : View.VISIBLE);
        custPage.setVisibility(cust ? View.VISIBLE : View.GONE);
        tabSms.setTypeface(cust ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
        tabCust.setTypeface(cust ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        if (cust) customers.refresh();
    }

    /** 고객 화면에서 '문자 쓰기'를 눌렀을 때 */
    public void fillRecipient(String name, String phone) {
        showTab(false);
        nameEt.setText(name);
        phoneEt.setText(phone);
        textEt.requestFocus();
    }

    /** 문자 권한 확인 (없으면 요청하고 false) */
    public boolean hasSmsPermission() {
        if (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQ_SMS_ONLY);
        return false;
    }

    private static final int REQ_SMS_ONLY = 14;
    private static final int REQ_CALL = 15;
    private String pendingCall = null;

    /** 바로 전화 걸기 (권한이 없으면 한 번 묻고, 거절하면 전화 앱에 번호만 띄움) */
    public void callNow(String phone) {
        String num = phone == null ? "" : phone.replaceAll("[^0-9+]", "");
        if (num.length() < 3) {
            toast("전화번호가 없어요");
            return;
        }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingCall = num;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + num)));
        } catch (Exception e) {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num)));
        }
    }

    /** 📞 버튼 만들기 */
    public Button callButton(String phone) {
        Button b = new Button(this);
        b.setText("📞");
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setOnClickListener(v -> callNow(phone));
        return b;
    }

    /** "김철수 주문 들어왔어" 같은 말이면 주문 기록 */
    private boolean tryRecordOrder(String text) {
        if (!text.contains("주문")) return false;
        if (!text.matches(".*(들어왔|들어옴|받았|기록|했어|했다|왔어|추가).*")) return false;
        if (text.matches(".*(보내|문자).*")) return false;
        CustomerStore.Customer cu = CustomerStore.nameIn(this, text);
        if (cu == null) {
            toast("고객 목록에서 이름을 못 찾았어요. 고객 탭에서 먼저 추가해 주세요");
            return true;
        }
        long now = System.currentTimeMillis();
        long when = text.contains("어제") ? now - 86400000L : now;
        if (CustomerStore.addOrder(this, cu, when)) {
            toast(cu.label() + " 고객 " + Cycle.md(when) + " 주문을 기록했어요");
        } else {
            toast("그날 주문은 이미 기록돼 있어요");
        }
        showTab(true);
        return true;
    }

    /** 배달 완료 문자를 보내면 그 손님 주문을 자동 기록 (없으면 고객 추가) */
    private void recordOrderFromDone(String name, String phone, String text, long at) {
        if (!text.contains("완료")) return;
        CustomerStore.Customer cu = CustomerStore.byPhone(this, phone);
        if (cu == null) {
            cu = new CustomerStore.Customer();
            cu.name = name;
            cu.phone = phone;
            CustomerStore.save(this, cu);
            cu = CustomerStore.byPhone(this, phone);
            if (cu == null) return;
            CustomerStore.addOrder(this, cu, at);
            toast("고객 목록에 추가하고 주문을 기록했어요");
        } else if (CustomerStore.addOrder(this, cu, at)) {
            toast("주문 기록도 같이 남겼어요");
        }
    }

    // ---------------- 말로 입력 ----------------

    private void startVoice() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "누구에게, 언제, 뭐라고 보낼지 말해 주세요");
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (ActivityNotFoundException e) {
            toast("음성 인식 앱이 없어요. 'Google' 앱을 설치하거나 글로 써 주세요.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == CustomersView.REQ_PICK && res == RESULT_OK) {
            customers.onPicked(data);
            return;
        }
        if (req == CustomersView.REQ_LIST_FILE && res == RESULT_OK) {
            customers.onListFile(data);
            return;
        }
        if (req == CustomersView.REQ_KAKAO_FILE && res == RESULT_OK) {
            customers.onKakaoFile(data);
            return;
        }
        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) {
                cmd.setText(r.get(0));
                analyze(r.get(0));
            }
        }
    }

    // ---------------- 분석 ----------------

    private void analyze(String text) {
        if (text.trim().isEmpty()) {
            toast("내용을 말하거나 써 주세요");
            return;
        }
        if (tryRecordOrder(text)) return;
        long now = System.currentTimeMillis();
        Parser.Result r = Parser.parse(text, now);

        nameEt.setText(r.name);
        phoneEt.setText(r.phone);
        if (r.phone.isEmpty() && !r.name.isEmpty()) {
            CustomerStore.Customer cu = CustomerStore.nameIn(this, r.name);
            if (cu == null) cu = CustomerStore.nameIn(this, text);
            if (cu != null) {
                nameEt.setText(cu.name);
                phoneEt.setText(cu.phone);
            } else {
                lookupContact(r.name);
            }
        }
        if (r.phone.isEmpty() && r.name.isEmpty()) toast("받는 사람을 못 알아들었어요. 이름이나 번호를 넣어 주세요");

        String when = r.deliveryAt != null ? Parser.describe(r.deliveryAt, now)
                : (!r.dayWord.isEmpty() ? r.dayWord : "오늘");
        String msg;
        switch (r.kind) {
            case "done": msg = fillTpl("done", r.name, when); break;
            case "absent": msg = fillTpl("absent", r.name, when); break;
            case "coming": msg = fillTpl("coming", r.name, when); break;
            default:
                msg = r.content.isEmpty() ? fillTpl("coming", r.name, when) : r.content;
        }
        textEt.setText(msg);
        textEt.setTag(when);

        sendAt = r.sendAt;
        updateSend();
    }

    private String fillTpl(String kind, String name, String when) {
        SharedPreferences sp = prefs();
        String def = kind.equals("done") ? DEF_DONE : kind.equals("absent") ? DEF_ABSENT : DEF_COMING;
        return Parser.fill(sp.getString("tpl_" + kind, def), sp.getString("shop", DEF_SHOP), name, when);
    }

    private Button tplButton(String label, String kind) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> {
            Object w = textEt.getTag();
            textEt.setText(fillTpl(kind, nameEt.getText().toString().trim(), w == null ? "오늘" : w.toString()));
        });
        return b;
    }

    // ---------------- 연락처 ----------------

    private void lookupContact(String name) {
        if (name.isEmpty()) {
            toast("이름을 먼저 넣어 주세요");
            return;
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingLookupName = name;
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
            return;
        }
        List<String[]> found = new ArrayList<>();
        try (Cursor c = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + name + "%"}, null)) {
            while (c != null && c.moveToNext()) {
                String n = c.getString(0), num = c.getString(1);
                boolean dup = false;
                for (String[] f : found) if (f[1].replaceAll("\\D", "").equals(num.replaceAll("\\D", ""))) dup = true;
                if (!dup) found.add(new String[]{n, num});
            }
        } catch (Exception e) {
            toast("연락처를 읽지 못했어요");
            return;
        }
        if (found.isEmpty()) {
            toast("연락처에서 '" + name + "'을(를) 못 찾았어요. 번호를 직접 넣어 주세요");
        } else if (found.size() == 1) {
            nameEt.setText(found.get(0)[0]);
            phoneEt.setText(found.get(0)[1]);
        } else {
            String[] items = new String[found.size()];
            for (int i = 0; i < items.length; i++) items[i] = found.get(i)[0] + "  " + found.get(i)[1];
            new AlertDialog.Builder(this)
                    .setTitle("누구에게 보낼까요?")
                    .setItems(items, (d, w) -> {
                        nameEt.setText(found.get(w)[0]);
                        phoneEt.setText(found.get(w)[1]);
                    })
                    .show();
        }
    }

    // ---------------- 시간 ----------------

    private void updateSend() {
        if (sendAt == null) {
            sendTv.setText("지금 바로 보내요");
            reserveBtn.setText("문자 보내기");
        } else {
            sendTv.setText(Parser.describe(sendAt, System.currentTimeMillis()) + "에 보내요");
            reserveBtn.setText("문자 예약하기");
        }
    }

    private void pickTime() {
        Calendar c = Calendar.getInstance();
        if (sendAt != null) c.setTimeInMillis(sendAt);
        new DatePickerDialog(this, (dv, y, m, d) -> {
            new TimePickerDialog(this, (tv, h, mi) -> {
                Calendar t = Calendar.getInstance();
                t.set(y, m, d, h, mi, 0);
                t.set(Calendar.MILLISECOND, 0);
                sendAt = t.getTimeInMillis();
                updateSend();
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    // ---------------- 예약 ----------------

    private void reserve() {
        String phone = phoneEt.getText().toString().trim();
        String text = textEt.getText().toString().trim();
        String name = nameEt.getText().toString().trim();
        if (phone.replaceAll("\\D", "").length() < 9) {
            toast("전화번호를 확인해 주세요");
            return;
        }
        if (text.isEmpty()) {
            toast("문자 내용을 넣어 주세요");
            return;
        }
        long now = System.currentTimeMillis();
        if (sendAt != null && sendAt < now - 60_000) {
            toast("이미 지난 시간이에요. 시간을 다시 골라 주세요");
            return;
        }
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQ_SMS);
            return;
        }
        long at = sendAt == null ? now : sendAt;
        String who = name.isEmpty() ? phone : name + " (" + phone + ")";
        String when = sendAt == null ? "지금 바로" : Parser.describe(at, now);
        new AlertDialog.Builder(this)
                .setTitle("이대로 보낼까요?")
                .setMessage("받는 사람: " + who + "\n보낼 시간: " + when + "\n\n" + text)
                .setPositiveButton(sendAt == null ? "보내기" : "예약하기", (d, w) -> {
                    JobStore.Job j = JobStore.add(this, name, phone, text, at);
                    JobStore.schedule(this, j);
                    recordOrderFromDone(name, phone, text, at);
                    toast(sendAt == null ? "보내는 중이에요" : "예약했어요");
                    clearForm();
                    listBox.postDelayed(this::refreshList, 1500);
                    refreshList();
                })
                .setNegativeButton("고치기", null)
                .show();
    }

    private void clearForm() {
        cmd.setText("");
        nameEt.setText("");
        phoneEt.setText("");
        textEt.setText("");
        textEt.setTag(null);
        sendAt = null;
        updateSend();
    }

    private void refreshList() {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<JobStore.Job> jobs = JobStore.all(this);
        Collections.reverse(jobs);
        long now = System.currentTimeMillis();
        int shown = 0;
        for (JobStore.Job j : jobs) {
            if (shown++ >= 30) break;
            LinearLayout row = new LinearLayout(this);
            row.setPadding(0, dp(8), 0, dp(8));
            TextView t = new TextView(this);
            String preview = j.text.replace("\n", " ");
            if (preview.length() > 40) preview = preview.substring(0, 40) + "…";
            t.setText("[" + j.status + "] " + Parser.describe(j.at, now) + "\n" + JobStore.label(j) + "\n" + preview);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            t.setTextColor(JobStore.PENDING.equals(j.status) ? Color.BLACK
                    : JobStore.FAILED.equals(j.status) ? Color.RED : Color.GRAY);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(callButton(j.phone));
            if (JobStore.PENDING.equals(j.status)) {
                Button cancel = new Button(this);
                cancel.setText("취소");
                final int id = j.id;
                cancel.setOnClickListener(v -> {
                    JobStore.cancel(this, id);
                    refreshList();
                });
                row.addView(cancel);
            }
            listBox.addView(row);
        }
        if (jobs.isEmpty()) listBox.addView(small("아직 예약한 문자가 없어요"));
    }

    // ---------------- 설정 ----------------

    void openSettings() {
        SharedPreferences sp = prefs();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(small("상호명 (문자에 '○○입니다'로 들어가요)"));
        EditText shop = new EditText(this);
        shop.setText(sp.getString("shop", DEF_SHOP));
        box.addView(shop);
        box.addView(small("배달 예정 문구"));
        EditText c1 = multi(sp.getString("tpl_coming", DEF_COMING));
        box.addView(c1);
        box.addView(small("배달 완료 문구"));
        EditText c2 = multi(sp.getString("tpl_done", DEF_DONE));
        box.addView(c2);
        box.addView(small("부재 시 문구"));
        EditText c3 = multi(sp.getString("tpl_absent", DEF_ABSENT));
        box.addView(c3);
        box.addView(small("{고객} = 김철수 고객님, {상호} = 상호명, {시간} = 내일 오전 10시처럼 바뀌어요"));

        box.addView(title("재주문 안내 (자동)"));
        android.widget.CheckBox autoOn = new android.widget.CheckBox(this);
        autoOn.setText("예상 주문일 전에 안내 문자 자동으로 보내기");
        autoOn.setChecked(CustomerStore.autoOn(this));
        box.addView(autoOn);
        box.addView(small("재주문 안내 문구 ({지난주문} = 12/05, {예상일} = 12/25)"));
        EditText c4 = multi(sp.getString("tpl_reorder", CustomerStore.DEF_REORDER));
        box.addView(c4);
        box.addView(small("주문 기록이 1번뿐인 고객의 기본 주기 (일)"));
        EditText defCycle = num(CustomerStore.defCycle(this));
        box.addView(defCycle);
        box.addView(small("예상 주문일 며칠 전에 보낼까요? (0 = 예상일 당일)"));
        EditText lead = num(CustomerStore.leadDays(this));
        box.addView(lead);
        box.addView(small("매일 몇 시에 보낼까요? (8~20시)"));
        EditText hour = num(CustomerStore.sendHour(this));
        box.addView(hour);
        ScrollView s = new ScrollView(this);
        s.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("설정")
                .setView(s)
                .setPositiveButton("저장", (d, w) -> {
                    sp.edit()
                            .putString("shop", shop.getText().toString().trim())
                            .putString("tpl_coming", c1.getText().toString())
                            .putString("tpl_done", c2.getText().toString())
                            .putString("tpl_absent", c3.getText().toString())
                            .putString("tpl_reorder", c4.getText().toString())
                            .putBoolean("auto_on", autoOn.isChecked())
                            .putInt("def_cycle", clamp(defCycle, 3, 120, 20))
                            .putInt("lead_days", clamp(lead, 0, 14, 2))
                            .putInt("send_hour", clamp(hour, 8, 20, 10))
                            .putBoolean("setupDone", true)
                            .apply();
                    CustomerStore.scheduleDaily(this);
                    if (customers != null) customers.refresh();
                    toast("저장했어요");
                })
                .setNegativeButton("닫기", (d, w) -> sp.edit().putBoolean("setupDone", true).apply())
                .show();
    }

    // ---------------- 권한 ----------------

    private void askBasicPermissions() {
        List<String> need = new ArrayList<>();
        for (String perm : new String[]{Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE}) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) need.add(perm);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_NOTI);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_CONTACTS) {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                    && pendingLookupName != null) {
                String n = pendingLookupName;
                pendingLookupName = null;
                lookupContact(n);
            }
        } else if (req == REQ_CALL) {
            String num = pendingCall;
            pendingCall = null;
            if (num == null) return;
            if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                callNow(num);
            } else {
                startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num)));
            }
        } else if (req == CustomersView.REQ_READ_SMS) {
            if (OrderSync.canReadSms(this)) {
                customers.smsImport();
            } else {
                showSmsHelp();
            }
        } else if (req == REQ_SMS_ONLY) {
            if (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                toast("문자 권한을 허용했어요. 다시 눌러 주세요");
            } else {
                showSmsHelp();
            }
        } else if (req == REQ_SMS) {
            if (checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                reserve();
            } else {
                showSmsHelp();
            }
        }
    }

    private void showSmsHelp() {
        new AlertDialog.Builder(this)
                .setTitle("문자 권한이 필요해요")
                .setMessage("직접 설치한 앱은 문자 권한이 막혀 있을 수 있어요.\n\n"
                        + "1. 아래 '설정 열기'를 눌러요\n"
                        + "2. 오른쪽 위 ⋮ 를 누르고 '제한된 설정 허용'을 눌러요\n"
                        + "3. 권한 → SMS → 허용\n\n"
                        + "그다음 앱으로 돌아와 다시 눌러 주세요.")
                .setPositiveButton("설정 열기", (d, w) -> {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                })
                .setNegativeButton("닫기", null)
                .show();
    }

    // ---------------- 작은 도구 ----------------

    private SharedPreferences prefs() {
        return getSharedPreferences("munja_settings", MODE_PRIVATE);
    }

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.BLACK);
        t.setPadding(0, dp(18), 0, dp(4));
        return t;
    }

    private TextView small(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private EditText num(int v) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(v));
        return e;
    }

    private static int clamp(EditText e, int min, int max, int def) {
        try {
            int v = Integer.parseInt(e.getText().toString().trim());
            return Math.max(min, Math.min(max, v));
        } catch (Exception ex) {
            return def;
        }
    }

    private EditText multi(String s) {
        EditText e = new EditText(this);
        e.setText(s);
        e.setMinLines(3);
        e.setGravity(android.view.Gravity.TOP);
        return e;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
