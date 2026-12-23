package com.changhyeon.munja;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 고객 관리 화면 */
public class CustomersView {

    public static final int REQ_PICK = 20;
    public static final int REQ_LIST_FILE = 21;
    public static final int REQ_KAKAO_FILE = 22;
    public static final int REQ_READ_SMS = 23;

    private final MainActivity a;
    private ScrollView root;
    private LinearLayout listBox;
    private EditText search;
    private TextView summary;
    private Button reviewBtn, kakaoBtn;

    public CustomersView(MainActivity a) {
        this.a = a;
    }

    public View build() {
        root = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, dp(40));
        root.addView(box);

        LinearLayout r1 = new LinearLayout(a);
        Button add = new Button(a);
        add.setText("+ 고객 추가");
        add.setOnClickListener(v -> editDialog(null, "", ""));
        r1.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        Button pick = new Button(a);
        pick.setText("연락처에서 추가");
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
            try {
                a.startActivityForResult(i, REQ_PICK);
            } catch (Exception e) {
                toast("연락처 앱을 열 수 없어요");
            }
        });
        r1.addView(pick, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(r1);

        Button dueBtn = new Button(a);
        dueBtn.setText("오늘 재주문 안내 대상 보기");
        dueBtn.setOnClickListener(v -> showDue());
        box.addView(dueBtn);

        reviewBtn = new Button(a);
        reviewBtn.setOnClickListener(v -> reviewDialog());
        box.addView(reviewBtn);

        TextView imTitle = new TextView(a);
        imTitle.setText("고객·주문 가져오기");
        imTitle.setTypeface(Typeface.DEFAULT_BOLD);
        imTitle.setPadding(0, dp(10), 0, 0);
        box.addView(imTitle);
        LinearLayout r2 = new LinearLayout(a);
        Button listBtn = new Button(a);
        listBtn.setText("리스트 넣기");
        listBtn.setOnClickListener(v -> importListDialog());
        r2.addView(listBtn, new LinearLayout.LayoutParams(0, -2, 1));
        Button smsBtn = new Button(a);
        smsBtn.setText("문자 내역에서");
        smsBtn.setOnClickListener(v -> smsImport());
        r2.addView(smsBtn, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(r2);
        LinearLayout r4 = new LinearLayout(a);
        Button kFile = new Button(a);
        kFile.setText("카톡 대화 파일");
        kFile.setOnClickListener(v -> kakaoFileHelp());
        r4.addView(kFile, new LinearLayout.LayoutParams(0, -2, 1));
        kakaoBtn = new Button(a);
        kakaoBtn.setOnClickListener(v -> kakaoToggle());
        r4.addView(kakaoBtn, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(r4);

        summary = new TextView(a);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        summary.setPadding(0, dp(6), 0, dp(6));
        box.addView(summary);

        search = new EditText(a);
        search.setHint("🔍 이름 · 번호 · 메모로 찾기");
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            public void onTextChanged(CharSequence s, int st, int b, int c) { }
            public void afterTextChanged(Editable e) { refresh(); }
        });
        box.addView(search);

        listBox = new LinearLayout(a);
        listBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(listBox);

        LinearLayout r3 = new LinearLayout(a);
        Button exp = new Button(a);
        exp.setText("백업 보내기");
        exp.setOnClickListener(v -> exportBackup());
        r3.addView(exp, new LinearLayout.LayoutParams(0, -2, 1));
        Button imp = new Button(a);
        imp.setText("백업 불러오기");
        imp.setOnClickListener(v -> importBackup());
        r3.addView(imp, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(r3);

        Button set = new Button(a);
        set.setText("설정 (안내 문구 · 주기 · 보내는 시각)");
        set.setOnClickListener(v -> a.openSettings());
        box.addView(set);

        refresh();
        return root;
    }

    // ---------------- 목록 ----------------

    public void refresh() {
        if (listBox == null) return;
        listBox.removeAllViews();
        long now = System.currentTimeMillis();
        List<CustomerStore.Customer> list = CustomerStore.all(a);
        String q = search.getText().toString().trim();

        // 안내 날짜가 가까운 순서
        list.sort((x, y) -> {
            Long rx = CustomerStore.remindDay(a, x), ry = CustomerStore.remindDay(a, y);
            if (rx == null && ry == null) return x.name.compareTo(y.name);
            if (rx == null) return 1;
            if (ry == null) return -1;
            return Long.compare(rx, ry);
        });

        int sc = OrderSync.suggestions(a).size();
        reviewBtn.setText(sc > 0 ? "🔔 확인할 주문 " + sc + "건 (새 손님 후보)" : "확인할 주문 없음");
        reviewBtn.setEnabled(sc > 0);
        kakaoBtn.setText(OrderSync.kakaoOn(a) ? "카톡 주문 감지 켜짐 ✓" : "카톡 주문 감지 켜기");

        int dueCount = 0;
        for (CustomerStore.Customer cu : list) if (CustomerStore.due(a, cu, now)) dueCount++;
        summary.setText("고객 " + list.size() + "명 · 오늘 안내 대상 " + dueCount + "명"
                + (CustomerStore.autoOn(a)
                ? " · 매일 " + CustomerStore.sendHour(a) + "시에 자동으로 보내요"
                : " · 자동 안내 꺼짐 (설정에서 켜기)"));

        for (CustomerStore.Customer cu : list) {
            if (!q.isEmpty() && !(cu.name.contains(q) || cu.phone.contains(q) || cu.memo.contains(q)
                    || CustomerStore.digits(cu.phone).contains(CustomerStore.digits(q)) && !CustomerStore.digits(q).isEmpty())) {
                continue;
            }
            TextView t = new TextView(a);
            t.setText(rowText(cu, now));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setTextColor(cu.optOut ? Color.GRAY : Color.BLACK);
            t.setPadding(dp(4), dp(10), dp(4), dp(10));
            LinearLayout row = new LinearLayout(a);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setBackgroundColor(CustomerStore.due(a, cu, now) ? 0xFFFFF3CD : Color.TRANSPARENT);
            final int id = cu.id;
            t.setOnClickListener(v -> detailDialog(id));
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            // 잘못 누르지 않게 글자와 버튼 사이를 띄움
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(64), dp(64));
            bp.leftMargin = dp(16);
            row.addView(a.callButton(cu.phone), bp);
            listBox.addView(row);
            View line = new View(a);
            line.setBackgroundColor(0xFFDDDDDD);
            listBox.addView(line, new LinearLayout.LayoutParams(-1, 1));
        }
        if (list.isEmpty()) {
            TextView t = new TextView(a);
            t.setText("\n아직 고객이 없어요.\n'+ 고객 추가'나 '연락처에서 추가'로 넣어 주세요.\n배달 완료 문자를 보내면 그 손님은 자동으로 추가돼요.");
            listBox.addView(t);
        }
    }

    private String rowText(CustomerStore.Customer cu, long now) {
        StringBuilder s = new StringBuilder();
        s.append(cu.label());
        if (!cu.name.isEmpty()) s.append("   ").append(cu.phone);
        if (!cu.memo.isEmpty()) s.append("\n📝 ").append(cu.memo);
        Long last = Cycle.lastOrder(cu.orders);
        if (last == null) {
            s.append("\n주문 기록 없음");
            return s.toString();
        }
        int cyc = Cycle.cycleDays(cu.orders, cu.cycle, CustomerStore.defCycle(a));
        s.append("\n마지막 주문 ").append(Cycle.md(last))
                .append(" · 주기 ").append(cyc).append("일")
                .append(cu.cycle > 0 ? "(직접)" : (Cycle.sorted(cu.orders).size() >= 2 ? "(자동)" : "(기본)"))
                .append(" · 주문 ").append(Cycle.sorted(cu.orders).size()).append("번");
        Long exp = CustomerStore.expected(a, cu);
        Long rd = CustomerStore.remindDay(a, cu);
        s.append("\n다음 예상 ").append(Cycle.md(exp)).append(" · 안내 ").append(Cycle.md(rd));
        if (cu.optOut) s.append("  [수신 거부]");
        else if (!cu.auto) s.append("  [자동 안내 끔]");
        else if (cu.remindedFor == last) s.append("  [안내 보냄 ✓]");
        else if (CustomerStore.due(a, cu, now)) s.append("  [오늘 안내]");
        else if (Cycle.daysBetween(last, now) > 180) s.append("  [6개월 지나 자동 안내 안 함]");
        return s.toString();
    }

    // ---------------- 고객 상세 ----------------

    private void detailDialog(int id) {
        CustomerStore.Customer cu = find(id);
        if (cu == null) return;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView info = new TextView(a);
        info.setText(rowText(cu, System.currentTimeMillis()) + "\n\n주문 기록: " + orderList(cu));
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        info.setTextColor(Color.BLACK);
        box.addView(info);

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(cu.label())
                .setView(sv)
                .setNegativeButton("닫기", null)
                .create();

        addAction(box, d, "✅ 오늘 주문 기록", () -> {
            if (CustomerStore.addOrder(a, cu, System.currentTimeMillis())) toast("오늘 주문을 기록했어요");
            else toast("오늘 주문은 이미 기록돼 있어요");
            refresh();
        });
        addAction(box, d, "📅 다른 날짜로 주문 기록", () -> pickDate(System.currentTimeMillis(), t -> {
            if (CustomerStore.addOrder(a, cu, t)) toast(Cycle.md(t) + " 주문을 기록했어요");
            refresh();
        }));
        if (!cu.orders.isEmpty()) {
            addAction(box, d, "↩ 마지막 주문 기록 지우기", () -> {
                Long last = Cycle.lastOrder(cu.orders);
                List<Long> keep = new ArrayList<>();
                for (Long o : cu.orders) if (Cycle.dayStart(o) != last) keep.add(o);
                cu.orders = keep;
                CustomerStore.save(a, cu);
                toast("지웠어요");
                refresh();
            });
            addAction(box, d, "📨 재주문 안내 지금 보내기", () -> confirmSendNow(cu));
        }
        addAction(box, d, "📞 전화 걸기", () -> a.callNow(cu.phone));
        addAction(box, d, "✉ 이 손님에게 문자 쓰기", () -> a.fillRecipient(cu.name, cu.phone));
        addAction(box, d, "✏ 정보 수정", () -> editDialog(cu, cu.name, cu.phone));
        addAction(box, d, cu.optOut ? "🔔 수신 거부 풀기" : "🚫 수신 거부로 표시 (안내 안 보냄)", () -> {
            cu.optOut = !cu.optOut;
            CustomerStore.save(a, cu);
            refresh();
        });
        addAction(box, d, "🗑 고객 삭제", () -> new AlertDialog.Builder(a)
                .setMessage(cu.label() + " 고객을 지울까요? 주문 기록도 함께 지워져요.")
                .setPositiveButton("지우기", (x, y) -> {
                    CustomerStore.delete(a, cu.id);
                    refresh();
                })
                .setNegativeButton("취소", null)
                .show());
        d.show();
    }

    private void addAction(LinearLayout box, AlertDialog d, String label, Runnable r) {
        Button b = new Button(a);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> {
            d.dismiss();
            r.run();
        });
        box.addView(b);
    }

    private String orderList(CustomerStore.Customer cu) {
        List<Long> s = Cycle.sorted(cu.orders);
        if (s.isEmpty()) return "없음";
        StringBuilder b = new StringBuilder();
        int from = Math.max(0, s.size() - 10);
        if (from > 0) b.append("… ");
        for (int i = from; i < s.size(); i++) {
            if (i > from) b.append(", ");
            b.append(Cycle.md(s.get(i)));
        }
        return b.toString();
    }

    private void confirmSendNow(CustomerStore.Customer cu) {
        String text = CustomerStore.reorderText(a, cu);
        new AlertDialog.Builder(a)
                .setTitle(cu.label() + "에게 보낼까요?")
                .setMessage(text)
                .setPositiveButton("보내기", (x, y) -> {
                    if (!a.hasSmsPermission()) return;
                    CustomerStore.sendReminder(a, cu, 0);
                    toast("보내는 중이에요");
                    refresh();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ---------------- 추가 · 수정 ----------------

    public void editDialog(CustomerStore.Customer existing, String name0, String phone0) {
        editDialog(existing, name0, phone0, existing == null ? "" : existing.kakaoName, null, null);
    }

    public void editDialog(CustomerStore.Customer existing, String name0, String phone0,
                           String kakao0, List<Long> days, Runnable onSaved) {
        final boolean isNew = existing == null;
        final boolean hasDays = days != null && !days.isEmpty();
        final CustomerStore.Customer cu = isNew ? new CustomerStore.Customer() : existing;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        EditText name = field(box, "이름", name0, InputType.TYPE_CLASS_TEXT);
        EditText phone = field(box, "전화번호", phone0, InputType.TYPE_CLASS_PHONE);
        EditText memo = field(box, "메모 (주소, 몇 통, 공동현관 비번 등)", cu.memo, InputType.TYPE_CLASS_TEXT);
        EditText kakao = field(box, "카톡 이름 (이름과 다를 때만)", kakao0 == null ? "" : kakao0, InputType.TYPE_CLASS_TEXT);
        EditText cycle = field(box, "주문 주기(일) — 비우면 주문 기록으로 자동 계산 (기본 "
                + CustomerStore.defCycle(a) + "일)", cu.cycle > 0 ? String.valueOf(cu.cycle) : "", InputType.TYPE_CLASS_NUMBER);
        CheckBox auto = new CheckBox(a);
        auto.setText("재주문 안내 문자 자동으로 보내기");
        auto.setChecked(cu.auto);
        box.addView(auto);

        final long[] lastOrder = {Cycle.dayStart(System.currentTimeMillis())};
        final CheckBox recordOrder = new CheckBox(a);
        Button dateBtn = new Button(a);
        if (isNew && hasDays) {
            StringBuilder ds = new StringBuilder("찾은 주문일: ");
            for (int i = 0; i < days.size(); i++) ds.append(i > 0 ? ", " : "").append(Cycle.md(days.get(i)));
            TextView dt = new TextView(a);
            dt.setText(ds.toString());
            box.addView(dt);
        } else if (isNew) {
            recordOrder.setText("마지막 주문일 기록하기");
            recordOrder.setChecked(true);
            box.addView(recordOrder);
            dateBtn.setText("마지막 주문일: " + Cycle.md(lastOrder[0]) + " (눌러서 바꾸기)");
            dateBtn.setOnClickListener(v -> pickDate(lastOrder[0], t -> {
                lastOrder[0] = t;
                dateBtn.setText("마지막 주문일: " + Cycle.md(t) + " (눌러서 바꾸기)");
            }));
            box.addView(dateBtn);
        }

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a)
                .setTitle(isNew ? "고객 추가" : "고객 정보 수정")
                .setView(sv)
                .setPositiveButton("저장", (d, w) -> {
                    String ph = phone.getText().toString().trim();
                    if (CustomerStore.digits(ph).length() < 9) {
                        toast("전화번호를 확인해 주세요");
                        return;
                    }
                    if (isNew) {
                        CustomerStore.Customer dup = CustomerStore.byPhone(a, ph);
                        if (dup != null) {
                            toast("이미 등록된 번호예요 (" + dup.label() + ")");
                            return;
                        }
                    }
                    cu.name = name.getText().toString().trim();
                    cu.phone = ph;
                    cu.memo = memo.getText().toString().trim();
                    cu.kakaoName = kakao.getText().toString().trim();
                    try {
                        cu.cycle = Integer.parseInt(cycle.getText().toString().trim());
                    } catch (Exception e) {
                        cu.cycle = 0;
                    }
                    cu.auto = auto.isChecked();
                    if (isNew && hasDays) {
                        for (Long dd : days) if (!cu.orders.contains(Cycle.dayStart(dd))) cu.orders.add(Cycle.dayStart(dd));
                    }
                    if (onSaved != null) onSaved.run();
                    if (isNew && (hasDays || recordOrder.isChecked())) {
                        if (!hasDays) cu.orders.add(lastOrder[0]);
                        // 기존 손님을 처음 넣을 때 이미 지난 안내가 한꺼번에 나가지 않게
                        if (CustomerStore.due(a, cu, System.currentTimeMillis())) {
                            askOverdue(cu);
                            return;
                        }
                    }
                    CustomerStore.save(a, cu);
                    toast("저장했어요");
                    refresh();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    /** 새로 넣은 손님이 이미 안내 날짜가 지났을 때 */
    private void askOverdue(CustomerStore.Customer cu) {
        new AlertDialog.Builder(a)
                .setTitle("안내 날짜가 이미 지났어요")
                .setMessage(cu.label() + " 고객은 예상 주문일이 가까워서 오늘 안내 대상이에요.\n다음 자동 안내 시간(매일 " + CustomerStore.sendHour(a) + "시)에 보낼까요?")
                .setPositiveButton("보내기", (d, w) -> {
                    CustomerStore.save(a, cu);
                    refresh();
                })
                .setNegativeButton("이번엔 건너뛰기", (d, w) -> {
                    Long last = Cycle.lastOrder(cu.orders);
                    cu.remindedFor = last == null ? 0 : last;
                    CustomerStore.save(a, cu);
                    refresh();
                })
                .show();
    }

    /** 연락처에서 고른 결과 */
    public void onPicked(Intent data) {
        if (data == null || data.getData() == null) return;
        try (Cursor c = a.getContentResolver().query(data.getData(),
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0), num = c.getString(1);
                CustomerStore.Customer dup = CustomerStore.byPhone(a, num);
                if (dup != null) {
                    toast("이미 등록된 고객이에요");
                    detailDialog(dup.id);
                } else {
                    editDialog(null, name == null ? "" : name, num == null ? "" : num);
                }
            }
        } catch (Exception e) {
            toast("연락처를 읽지 못했어요");
        }
    }

    // ---------------- 오늘 대상 ----------------

    private void showDue() {
        List<CustomerStore.Customer> due = CustomerStore.dueList(a, System.currentTimeMillis());
        if (due.isEmpty()) {
            toast("오늘 안내 보낼 고객이 없어요");
            return;
        }
        StringBuilder s = new StringBuilder();
        for (CustomerStore.Customer cu : due) {
            s.append("• ").append(cu.label()).append(" (마지막 주문 ")
                    .append(Cycle.md(Cycle.lastOrder(cu.orders))).append(")\n");
        }
        s.append("\n예시 문자:\n").append(CustomerStore.reorderText(a, due.get(0)));
        new AlertDialog.Builder(a)
                .setTitle("오늘 안내 대상 " + due.size() + "명")
                .setMessage(s.toString())
                .setPositiveButton("지금 다 보내기", (d, w) -> {
                    if (!a.hasSmsPermission()) return;
                    int n = 0;
                    for (CustomerStore.Customer cu : due) {
                        if (n >= 40) break;
                        CustomerStore.sendReminder(a, cu, 1000L + n * 20000L);
                        n++;
                    }
                    toast(n + "명에게 20초 간격으로 보내요");
                    refresh();
                })
                .setNegativeButton("나중에 (자동 시간에 보내기)", null)
                .show();
    }

    // ---------------- 백업 ----------------

    private void exportBackup() {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, "문자 비서 고객 백업");
        i.putExtra(Intent.EXTRA_TEXT, CustomerStore.exportJson(a));
        a.startActivity(Intent.createChooser(i, "백업 보낼 곳 (카톡 나에게 보내기 등)"));
    }

    private void importBackup() {
        EditText e = new EditText(a);
        e.setHint("백업 글을 여기에 붙여 넣으세요");
        e.setMinLines(4);
        new AlertDialog.Builder(a)
                .setTitle("백업 불러오기")
                .setView(e)
                .setPositiveButton("불러오기", (d, w) -> {
                    try {
                        int n = CustomerStore.importJson(a, e.getText().toString());
                        toast("고객 " + n + "명을 불러왔어요");
                        refresh();
                    } catch (Exception ex) {
                        toast("백업 글이 올바르지 않아요");
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ---------------- 리스트 넣기 ----------------

    private void importListDialog() {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView help = new TextView(a);
        help.setText("한 줄에 손님 한 명씩 붙여 넣으세요.\n"
                + "이름, 전화번호, 주문 날짜(여러 개 가능), 메모 — 순서는 상관없어요.\n\n"
                + "예)\n김철수 010-1234-5678 11/20 12/05\n홍길동, 01098765432, 2026-12-10, 3통 공동현관 1234\n\n"
                + "엑셀은 칸을 통째로 복사해서 붙여 넣으면 돼요.");
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        box.addView(help);
        EditText e = new EditText(a);
        e.setMinLines(6);
        e.setGravity(android.view.Gravity.TOP);
        e.setHint("여기에 붙여 넣기");
        box.addView(e);
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a)
                .setTitle("리스트 넣기")
                .setView(sv)
                .setPositiveButton("다음", (d, w) -> previewImport(e.getText().toString()))
                .setNeutralButton("파일에서 (CSV·TXT)", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*", "text/csv", "text/comma-separated-values", "application/csv"});
                    a.startActivityForResult(i, REQ_LIST_FILE);
                })
                .setNegativeButton("취소", null)
                .show();
    }

    public void onListFile(Intent data) {
        if (data == null || data.getData() == null) return;
        try {
            previewImport(OrderSync.readText(a, data.getData()));
        } catch (Exception e) {
            toast("파일을 읽지 못했어요. 엑셀 파일(.xlsx)이면 'CSV'로 저장하거나 칸을 복사해 붙여 넣어 주세요");
        }
    }

    private void previewImport(String text) {
        long now = System.currentTimeMillis();
        List<OrderText.Row> rows = OrderText.parseList(text, now);
        if (rows.isEmpty()) {
            toast("전화번호가 있는 줄을 못 찾았어요");
            return;
        }
        int newCount = 0;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            OrderText.Row r = rows.get(i);
            boolean exists = CustomerStore.byPhone(a, r.phone) != null;
            if (!exists) newCount++;
            if (i < 15) {
                s.append(exists ? "↻ " : "+ ").append(r.name.isEmpty() ? "(이름 없음)" : r.name)
                        .append("  ").append(r.phone);
                if (!r.dates.isEmpty()) {
                    s.append("  주문 ");
                    for (int k = 0; k < r.dates.size(); k++) s.append(k > 0 ? "," : "").append(Cycle.md(r.dates.get(k)));
                }
                s.append("\n");
            }
        }
        if (rows.size() > 15) s.append("… 외 ").append(rows.size() - 15).append("명\n");
        s.append("\n+ 새 고객 ").append(newCount).append("명, ↻ 이미 있는 고객 ")
                .append(rows.size() - newCount).append("명 (주문 날짜만 합쳐요)");
        new AlertDialog.Builder(a)
                .setTitle(rows.size() + "명을 찾았어요")
                .setMessage(s.toString())
                .setPositiveButton("넣기", (d, w) -> applyImport(rows))
                .setNegativeButton("취소", null)
                .show();
    }

    private void applyImport(List<OrderText.Row> rows) {
        List<CustomerStore.Customer> touched = new ArrayList<>();
        for (OrderText.Row r : rows) {
            CustomerStore.Customer cu = CustomerStore.byPhone(a, r.phone);
            if (cu == null) {
                cu = new CustomerStore.Customer();
                cu.name = r.name;
                cu.phone = r.phone;
                cu.memo = r.memo;
                for (Long t : r.dates) if (!cu.orders.contains(Cycle.dayStart(t))) cu.orders.add(Cycle.dayStart(t));
                CustomerStore.save(a, cu);
                cu = CustomerStore.byPhone(a, r.phone);
            } else {
                if (cu.name.isEmpty()) cu.name = r.name;
                if (cu.memo.isEmpty()) cu.memo = r.memo;
                for (Long t : r.dates) if (!cu.orders.contains(Cycle.dayStart(t))) cu.orders.add(Cycle.dayStart(t));
                CustomerStore.save(a, cu);
            }
            if (cu != null) touched.add(cu);
        }
        toast(rows.size() + "명을 넣었어요");
        refresh();
        askOverdueMany(touched);
    }

    /** 가져온 고객 중 이미 안내 날짜가 지난 사람이 있으면 물어봄 */
    private void askOverdueMany(List<CustomerStore.Customer> list) {
        long now = System.currentTimeMillis();
        List<CustomerStore.Customer> due = new ArrayList<>();
        for (CustomerStore.Customer cu : list) if (CustomerStore.due(a, cu, now)) due.add(cu);
        if (due.isEmpty()) return;
        new AlertDialog.Builder(a)
                .setTitle("안내 날짜가 이미 된 고객 " + due.size() + "명")
                .setMessage("예상 주문일이 가까운 손님들이에요.\n다음 자동 안내 시간(매일 "
                        + CustomerStore.sendHour(a) + "시)에 재주문 안내를 보낼까요?")
                .setPositiveButton("보내기", null)
                .setNegativeButton("이번엔 건너뛰기", (d, w) -> {
                    for (CustomerStore.Customer cu : due) {
                        Long last = Cycle.lastOrder(cu.orders);
                        cu.remindedFor = last == null ? 0 : last;
                        CustomerStore.save(a, cu);
                    }
                    refresh();
                })
                .show();
    }

    // ---------------- 문자 내역에서 가져오기 ----------------

    public void smsImport() {
        if (!OrderSync.canReadSms(a)) {
            new AlertDialog.Builder(a)
                    .setTitle("문자 읽기 권한이 필요해요")
                    .setMessage("받은 문자·보낸 문자에서 주문과 '거부' 답장을 찾아요.\n"
                            + "문자 내용은 이 휴대폰 안에서만 확인하고, 어디로도 보내지 않아요 (이 앱은 인터넷을 아예 못 써요).\n\n"
                            + "허용 창이 안 뜨거나 막혀 있으면: 설정 → 애플리케이션 → 문자 비서 → ⋮ → '제한된 설정 허용' → 권한 → SMS 허용")
                    .setPositiveButton("허용하기", (d, w) ->
                            a.requestPermissions(new String[]{android.Manifest.permission.READ_SMS}, REQ_READ_SMS))
                    .setNegativeButton("취소", null)
                    .show();
            return;
        }
        String[] items = {"최근 3개월", "최근 6개월", "최근 12개월"};
        int[] months = {3, 6, 12};
        new AlertDialog.Builder(a)
                .setTitle("문자 내역 어디까지 볼까요?")
                .setItems(items, (d, w) -> runSmsScan(months[w]))
                .show();
    }

    private void runSmsScan(int months) {
        toast("문자 내역을 살펴보는 중이에요…");
        new Thread(() -> {
            OrderSync.Result r = OrderSync.scanMonths(a, months);
            a.runOnUiThread(() -> {
                refresh();
                new AlertDialog.Builder(a)
                        .setTitle("문자 내역 확인 끝")
                        .setMessage("살펴본 문자 " + r.scanned + "개\n\n"
                                + "• 등록된 고객 주문 " + r.ordersAdded + "건 기록\n"
                                + "• 수신 거부 처리 " + r.optOuts + "명\n"
                                + "• 새 손님 후보 " + r.newSuggest + "명 (확인 필요)\n\n"
                                + "앞으로는 매일 자동 안내 전에 새 문자를 확인해서 주문 기록과 '거부' 답장을 알아서 반영해요.")
                        .setPositiveButton(r.newSuggest > 0 ? "새 손님 후보 보기" : "확인", (d, w) -> {
                            if (r.newSuggest > 0) reviewDialog();
                        })
                        .show();
            });
        }).start();
    }

    // ---------------- 카톡 ----------------

    private void kakaoFileHelp() {
        new AlertDialog.Builder(a)
                .setTitle("카톡 대화 파일 불러오기")
                .setMessage("지난 카톡 주문 날짜를 가져와요.\n\n"
                        + "1. 카톡에서 손님과의 1:1 대화방을 열어요\n"
                        + "2. 오른쪽 위 ≡ → 아래 ⚙(설정) → '대화 내용 내보내기'\n"
                        + "3. '텍스트만 보내기' → '내 파일에 저장'\n"
                        + "4. 여기서 '파일 고르기'를 눌러 저장한 파일을 골라요\n\n"
                        + "대화 상대 이름으로 고객을 찾고, 주문한 날짜들을 기록해요.")
                .setPositiveButton("파일 고르기", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    a.startActivityForResult(i, REQ_KAKAO_FILE);
                })
                .setNegativeButton("취소", null)
                .show();
    }

    public void onKakaoFile(Intent data) {
        if (data == null || data.getData() == null) return;
        OrderText.KakaoChat chat;
        try {
            chat = OrderText.parseKakao(OrderSync.readText(a, data.getData()));
        } catch (Exception e) {
            toast("파일을 읽지 못했어요. '텍스트만 보내기'로 저장한 .txt 파일을 골라 주세요");
            return;
        }
        if (chat.msgs.isEmpty()) {
            toast("카톡 대화 내용을 찾지 못했어요. 카톡에서 내보낸 .txt 파일이 맞는지 확인해 주세요");
            return;
        }
        List<Long> days = OrderText.orderDays(chat);
        if (days.isEmpty()) {
            toast("이 대화에서 주문 같은 메시지를 못 찾았어요");
            return;
        }
        String who = chat.title;
        if (who.isEmpty()) {
            // 제목이 없으면 가장 많이 말한 사람
            java.util.Map<String, Integer> cnt = new java.util.HashMap<>();
            for (OrderText.KakaoMsg m : chat.msgs) cnt.put(m.who, cnt.getOrDefault(m.who, 0) + 1);
            int best = 0;
            for (java.util.Map.Entry<String, Integer> en : cnt.entrySet()) {
                if (en.getValue() > best) { best = en.getValue(); who = en.getKey(); }
            }
        }
        final String fwho = who;
        CustomerStore.Customer cu = OrderSync.byKakaoName(a, who);
        StringBuilder ds = new StringBuilder();
        for (int i = 0; i < days.size(); i++) ds.append(i > 0 ? ", " : "").append(Cycle.md(days.get(i)));
        if (cu != null) {
            new AlertDialog.Builder(a)
                    .setTitle(cu.label() + " 고객 주문 " + days.size() + "건")
                    .setMessage("찾은 주문일: " + ds + "\n\n기록할까요?")
                    .setPositiveButton("기록하기", (d, w) -> {
                        int n = 0;
                        for (Long t : days) if (CustomerStore.addOrder(a, cu, t)) n++;
                        toast(n + "건 기록했어요");
                        refresh();
                    })
                    .setNegativeButton("취소", null)
                    .show();
        } else {
            for (Long t : days) OrderSync.addSuggestion(a, "카톡 파일", fwho, "", t, "카톡 대화에서 찾은 주문");
            toast("'" + fwho + "'님은 아직 고객 목록에 없어서 '확인할 주문'에 넣었어요");
            refresh();
            reviewDialog();
        }
    }

    private void kakaoToggle() {
        boolean on = OrderSync.kakaoOn(a);
        new AlertDialog.Builder(a)
                .setTitle(on ? "카톡 주문 감지가 켜져 있어요" : "카톡 주문 감지 켜기")
                .setMessage("카톡 1:1 대화로 주문이 오면 알림을 보고 주문 날짜를 자동으로 기록해요.\n\n"
                        + "• 카카오톡 알림만 보고, 다른 앱 알림은 보지 않아요\n"
                        + "• 이 앱은 인터넷을 아예 못 써서 내용이 밖으로 나가지 않아요\n"
                        + "• 카톡 알림이 꺼져 있거나, 대화방을 보고 있을 때 온 메시지는 못 봐요\n"
                        + "• 단톡방은 건너뛰어요\n\n"
                        + "다음 화면에서 '문자 비서'를 찾아 허용해 주세요.\n"
                        + "(허용이 막혀 있으면: 설정 → 애플리케이션 → 문자 비서 → ⋮ → '제한된 설정 허용' 후 다시)")
                .setPositiveButton(on ? "설정 열기 (끄기)" : "설정 열기", (d, w) -> {
                    try {
                        a.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                    } catch (Exception e) {
                        toast("설정 → 알림 → 기기 및 앱 알림(알림 읽기)에서 켜 주세요");
                    }
                })
                .setNegativeButton("닫기", null)
                .show();
    }

    // ---------------- 확인할 주문 ----------------

    private void reviewDialog() {
        List<OrderSync.Suggest> list = OrderSync.suggestions(a);
        if (list.isEmpty()) {
            toast("확인할 주문이 없어요");
            refresh();
            return;
        }
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            OrderSync.Suggest s = list.get(i);
            StringBuilder b = new StringBuilder();
            b.append("[").append(s.source).append("] ")
                    .append(s.who.isEmpty() ? "(이름 모름)" : s.who);
            if (!s.phone.isEmpty()) b.append("  ").append(s.phone);
            b.append("\n주문 ");
            for (int k = 0; k < s.days.size() && k < 6; k++) b.append(k > 0 ? ", " : "").append(Cycle.md(s.days.get(k)));
            if (s.days.size() > 6) b.append(" …");
            String t = s.text.replace("\n", " ");
            if (t.length() > 30) t = t.substring(0, 30) + "…";
            b.append("\n\"").append(t).append("\"");
            items[i] = b.toString();
        }
        new AlertDialog.Builder(a)
                .setTitle("확인할 주문 " + list.size() + "건 — 눌러서 처리")
                .setItems(items, (d, w) -> suggestionActions(list.get(w)))
                .setNegativeButton("닫기", null)
                .show();
    }

    private void suggestionActions(OrderSync.Suggest s) {
        String[] acts = s.phone.isEmpty()
                ? new String[]{"새 고객으로 추가", "이미 있는 고객과 같은 사람이에요", "주문 아님 (다시 안 보이기)"}
                : new String[]{"새 고객으로 추가", "이미 있는 고객과 같은 사람이에요", "주문 아님 (다시 안 보이기)", "📞 전화 걸기"};
        new AlertDialog.Builder(a)
                .setTitle(s.who.isEmpty() ? s.phone : s.who)
                .setItems(acts, (d, w) -> {
                    if (w == 0) {
                        boolean kakao = s.source.startsWith("카톡");
                        editDialog(null, s.who, s.phone, kakao ? s.who : "", s.days, () -> {
                            OrderSync.removeSuggestion(a, s.id);
                            a.runOnUiThread(this::refresh);
                        });
                    } else if (w == 1) {
                        linkToExisting(s);
                    } else if (w == 3) {
                        a.callNow(s.phone);
                    } else {
                        OrderSync.ignore(a, s);
                        refresh();
                        reviewDialog();
                    }
                })
                .show();
    }

    private void linkToExisting(OrderSync.Suggest s) {
        List<CustomerStore.Customer> all = CustomerStore.all(a);
        if (all.isEmpty()) {
            toast("아직 고객이 없어요. '새 고객으로 추가'를 눌러 주세요");
            return;
        }
        all.sort((x, y) -> x.label().compareTo(y.label()));
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).label() + "  " + all.get(i).phone;
        new AlertDialog.Builder(a)
                .setTitle("누구와 같은 사람인가요?")
                .setItems(names, (d, w) -> {
                    CustomerStore.Customer cu = all.get(w);
                    for (Long t : s.days) CustomerStore.addOrder(a, cu, t);
                    cu = CustomerStore.byPhone(a, cu.phone);
                    if (cu != null && s.source.startsWith("카톡") && !s.who.isEmpty() && !s.who.equals(cu.name)) {
                        cu.kakaoName = s.who; // 다음부터 카톡 이름으로 바로 찾기
                        CustomerStore.save(a, cu);
                    }
                    OrderSync.removeSuggestion(a, s.id);
                    toast("연결했어요");
                    refresh();
                })
                .show();
    }

    // ---------------- 도구 ----------------

    interface DateCb { void on(long t); }

    private void pickDate(long init, DateCb cb) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(init);
        new DatePickerDialog(a, (v, y, m, d) -> {
            Calendar t = Calendar.getInstance();
            t.set(y, m, d, 0, 0, 0);
            cb.on(Cycle.dayStart(t.getTimeInMillis()));
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private CustomerStore.Customer find(int id) {
        for (CustomerStore.Customer cu : CustomerStore.all(a)) if (cu.id == id) return cu;
        return null;
    }

    private EditText field(LinearLayout box, String label, String value, int type) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(8), 0, 0);
        box.addView(t);
        EditText e = new EditText(a);
        e.setInputType(type);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private void toast(String s) {
        Toast.makeText(a, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
