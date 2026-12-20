package dev.archea.usage;
import android.test.InstrumentationTestCase;
import android.content.Context;
import android.content.Intent;
import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetHostView;
import android.content.ComponentName;
import android.view.ViewGroup;
import android.widget.TextView;
import org.json.JSONObject;

public class UsageTest extends InstrumentationTestCase {
    public void testEncryptionRoundTrip() throws Exception {
        Context context=getInstrumentation().getTargetContext();
        String secret="{\"url\":\"https://example.com\",\"username\":\"usage\",\"password\":\"test-secret\"}";
        Secrets.save(context,secret);
        assertEquals(secret,Secrets.read(context));
        assertFalse(context.getSharedPreferences("usage",Context.MODE_PRIVATE).getString("secret","").contains("test-secret"));
    }
    public void testMissingAndZeroReadings() throws Exception {
        JSONObject data=new JSONObject("{\"meters\":[{\"label\":\"GreenPT\",\"windows\":[],\"balance\":null,\"updatedAt\":null,\"stale\":true},{\"label\":\"Codex\",\"windows\":[{\"label\":\"weekly\",\"usedPercent\":0,\"resetsAt\":\"2026-10-08T00:00:00Z\"}],\"balance\":null,\"updatedAt\":\"2026-10-02T00:00:00Z\",\"stale\":false}]} ");
        String text=Api.render(data);
        assertTrue(text.contains("GreenPT: brak danych"));assertTrue(text.contains("weekly 0%"));assertTrue(text.contains("Reset: "));
        JSONObject zero=new JSONObject("{\"meters\":[{\"label\":\"GreenPT\",\"windows\":[],\"balance\":{\"amount\":0,\"currency\":\"EUR\"},\"updatedAt\":\"2026-10-12T12:05:00Z\",\"stale\":false,\"error\":null}]}");
        String zeroText=Api.render(zero);
        assertTrue(zeroText.contains("0.00 EUR"));
        assertFalse(zeroText.contains("nieaktualne"));
        JSONObject rejected=new JSONObject("{\"meters\":[{\"label\":\"GreenPT\",\"windows\":[],\"balance\":{\"amount\":1.5,\"currency\":\"EUR\"},\"updatedAt\":\"2026-10-12T12:05:00Z\",\"stale\":true,\"error\":\"provider_http_401\"}]}");
        String rejectedText=Api.render(rejected);
        assertTrue(rejectedText.contains("1.50 EUR"));
        assertTrue(rejectedText.contains("nieaktualne"));
        assertTrue(rejectedText.contains("odrzucony klucz"));
        assertEquals("brak środków",Api.errorLabel("provider_http_402"));
        assertEquals("limit zapytań",Api.errorLabel("provider_http_429"));
        assertEquals("niepoprawny pomiar",Api.errorLabel("invalid_response"));
        assertEquals("awaria sieci",Api.errorLabel("provider_unavailable"));
        assertEquals("0.00001815",Api.money(0.00001815));
    }
    public void testLegacySnapshotExcludesGrokFromStatusAndSettings() throws Exception {
        JSONObject legacy=new JSONObject(meter("Grok",100)).put("id","grok").put("updatedAt","2026-12-01T10:00:00Z");
        JSONObject data=Api.parseSnapshot("{\"meters\":["+legacy+","+meter("Codex",30)+"]}");
        org.json.JSONArray meters=data.getJSONArray("meters");
        assertEquals(1,meters.length());
        assertEquals(0,Api.worstLevel(meters));
        assertEquals("Najwyższe zużycie: 30% · stan "+Api.clock(java.time.Instant.parse("2026-10-02T00:00:00Z")),Api.summary(meters));
        assertFalse(Api.render(data).contains("Grok"));
    }
    public void testAntigravityNarrowCard() throws Exception {
        Context context=getInstrumentation().getTargetContext();
        Activity activity=getInstrumentation().startActivitySync(new Intent(context,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            getInstrumentation().runOnMainSync(()->{
                try {
                    android.widget.LinearLayout row=new android.widget.LinearLayout(activity);
                    android.view.View card=UsageWidget.card(context,new JSONObject(antigravity()),200,10).apply(activity,row);
                    row.addView(card);
                    float density=context.getResources().getDisplayMetrics().density;
                    int width=Math.round(125*density);
                    row.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));
                    row.layout(0,0,width,row.getMeasuredHeight());
                    assertUnclipped(card.findViewById(R.id.provider_name));
                    assertUnclipped(card.findViewById(R.id.provider_value));
                    assertEquals("100%",((TextView)card.findViewById(R.id.provider_value)).getText().toString());
                    assertNoRemainingWording(card);
                    ViewGroup windows=card.findViewById(R.id.windows);
                    assertEquals("87.5%",((TextView)windows.getChildAt(0).findViewById(R.id.window_percent)).getText().toString());
                    assertEquals("100%",((TextView)windows.getChildAt(1).findViewById(R.id.window_percent)).getText().toString());
                    assertEquals("0%",((TextView)windows.getChildAt(2).findViewById(R.id.window_percent)).getText().toString());
                    for(int i=0;i<windows.getChildCount();i++) {
                        assertUnclipped(windows.getChildAt(i).findViewById(R.id.window_label));
                        assertUnclipped(windows.getChildAt(i).findViewById(R.id.window_percent));
                    }
                } catch(Exception error) { throw new RuntimeException(error); }
            });
        } finally { getInstrumentation().runOnMainSync(activity::finish); }
    }
    public void testSettingsAndWidgetRendering() throws Exception {
        Context context=getInstrumentation().getTargetContext();
        Intent intent=new Intent(context,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity=getInstrumentation().startActivitySync(intent);
        assertNotNull(activity);
        AppWidgetHost host=new AppWidgetHost(context,99);
        int widgetId=host.allocateAppWidgetId();
        try {
            Secrets.save(context,"{\"url\":\"http://example.com\",\"username\":\"usage\",\"password\":\"test-secret\"}");
            AppWidgetManager manager=AppWidgetManager.getInstance(context);
            assertTrue("Launcher bind permission needed",manager.bindAppWidgetIdIfAllowed(widgetId,new ComponentName(context,UsageWidget.class)));
            // Let the initial widget update complete before installing the rendering fixture.
            Thread.sleep(1000);
            RefreshJob.cancel(context);
            long idleDeadline=android.os.SystemClock.elapsedRealtime()+3000;
            while(RefreshJob.isRefreshing() && android.os.SystemClock.elapsedRealtime()<idleDeadline)Thread.sleep(20);
            assertFalse("Initial refresh stopped",RefreshJob.isRefreshing());
            String snapshot="{\"meters\":["+claude()+","+antigravity()+","+meter("Codex",80)+","+meter("Grok",110)+","+balance()+","+greenpt()+","+secondGreenpt()+"]}";
            context.getSharedPreferences("usage",Context.MODE_PRIVATE).edit().putString("snapshot",snapshot).remove("error").commit();
            final AppWidgetHostView[] view=new AppWidgetHostView[1];
            getInstrumentation().runOnMainSync(()->{
                host.startListening();
                view[0]=host.createView(activity,widgetId,manager.getAppWidgetInfo(widgetId));
                android.widget.FrameLayout frame=new android.widget.FrameLayout(activity);
                float density=context.getResources().getDisplayMetrics().density;
                frame.addView(view[0],new android.widget.FrameLayout.LayoutParams(Math.round(250*density),Math.round(540*density)));
                activity.setContentView(frame);
                UsageWidget.draw(context);
            });
            getInstrumentation().waitForIdleSync();
            ViewGroup rowOne=showRow(view[0],0);
            getInstrumentation().runOnMainSync(()->{
                ViewGroup row=rowOne;
                assertEquals("Six cards remain after filtering the old snapshot",3,((android.widget.ListView)view[0].findViewById(R.id.cards)).getCount());
                assertEquals(2,row.getChildCount());
                android.view.View claude=row.getChildAt(0);
                assertEquals("Claude",((TextView)claude.findViewById(R.id.provider_name)).getText().toString());
                assertEquals("82.5%",((TextView)claude.findViewById(R.id.provider_value)).getText().toString());
                ViewGroup claudeWindows=claude.findViewById(R.id.windows);
                assertEquals(3,claudeWindows.getChildCount());
                TextView fiveHours=claudeWindows.getChildAt(0).findViewById(R.id.window_label);
                assertTrue(fiveHours.getText().toString(),fiveHours.getText().toString().matches("5 h · do \\S+ [0-9]{2}:[0-9]{2}"));
                assertEquals("9%",((TextView)claudeWindows.getChildAt(0).findViewById(R.id.window_percent)).getText().toString());
                assertEquals("3%",((TextView)claudeWindows.getChildAt(1).findViewById(R.id.window_percent)).getText().toString());
                TextView fable=claudeWindows.getChildAt(2).findViewById(R.id.window_label);
                assertEquals("Fable · do "+Api.shortResetLabel(java.time.Instant.parse("2026-11-10T12:00:00Z")),fable.getText().toString());
                TextView fablePercent=claudeWindows.getChildAt(2).findViewById(R.id.window_percent);
                assertEquals("82.5%",fablePercent.getText().toString());
                assertEquals(UsageWidget.WARNING,fablePercent.getCurrentTextColor());
                android.widget.ImageView fableBar=claudeWindows.getChildAt(2).findViewById(R.id.meter);
                android.graphics.Bitmap fableBitmap=((android.graphics.drawable.BitmapDrawable)fableBar.getDrawable()).getBitmap();
                assertEquals(UsageWidget.WARNING,fableBitmap.getPixel(fableBitmap.getWidth()/2,fableBitmap.getHeight()/2));
                // Sample inside the track, away from its antialiased rounded edge.
                assertEquals(UsageWidget.TRACK,fableBitmap.getPixel(Math.round((fableBitmap.getWidth()-1)*0.95f),fableBitmap.getHeight()/2));
                assertUnclipped(fable);
                assertUnclipped(fablePercent);
                assertEquals("Fresh cards hide their status line",android.view.View.GONE,claude.findViewById(R.id.provider_updated).getVisibility());
                assertUnclipped(fiveHours);
                android.view.View ag=row.getChildAt(1);
                assertEquals("Antigravity · Gemini",((TextView)ag.findViewById(R.id.provider_name)).getText().toString());
                assertEquals("100%",((TextView)ag.findViewById(R.id.provider_value)).getText().toString());
                assertEquals(UsageWidget.CRITICAL,((TextView)ag.findViewById(R.id.provider_value)).getCurrentTextColor());
                assertNoRemainingWording(ag);
                ViewGroup windows=ag.findViewById(R.id.windows);
                assertEquals(3,windows.getChildCount());
                assertEquals("87.5%",((TextView)windows.getChildAt(0).findViewById(R.id.window_percent)).getText().toString());
                assertEquals("100%",((TextView)windows.getChildAt(1).findViewById(R.id.window_percent)).getText().toString());
                assertEquals("0%",((TextView)windows.getChildAt(2).findViewById(R.id.window_percent)).getText().toString());
                assertEquals(UsageWidget.WARNING,((TextView)windows.getChildAt(0).findViewById(R.id.window_percent)).getCurrentTextColor());
                assertEquals(UsageWidget.CRITICAL,((TextView)windows.getChildAt(1).findViewById(R.id.window_percent)).getCurrentTextColor());
                assertEquals(UsageWidget.ACCENT,((TextView)windows.getChildAt(2).findViewById(R.id.window_percent)).getCurrentTextColor());
                // The bar fills to the consumed share: 87.5% used is filled at 80% and empty at 95%.
                assertEquals(UsageWidget.WARNING,barPixel(ag,0.8f));
                assertEquals(UsageWidget.TRACK,barPixel(ag,0.95f));
                assertTrue(((TextView)windows.getChildAt(0).findViewById(R.id.window_label)).getText().toString().startsWith("Gemini · tydzień · do "));
                assertUnclipped(ag.findViewById(R.id.provider_name));
                assertUnclipped(ag.findViewById(R.id.provider_value));
                for(int i=0;i<windows.getChildCount();i++) {
                    assertUnclipped(windows.getChildAt(i).findViewById(R.id.window_label));
                    assertUnclipped(windows.getChildAt(i).findViewById(R.id.window_percent));
                }
            });
            ViewGroup rowTwo=showRow(view[0],1);
            getInstrumentation().runOnMainSync(()->{
                android.view.View codex=rowTwo.getChildAt(0);
                assertEquals("Codex",((TextView)codex.findViewById(R.id.provider_name)).getText().toString());
                TextView first=codex.findViewById(R.id.provider_value);
                assertEquals("80%",first.getText().toString());
                assertEquals(android.graphics.Color.parseColor("#ffd166"),first.getCurrentTextColor());
                ViewGroup windows=codex.findViewById(R.id.windows);
                TextView label=windows.getChildAt(0).findViewById(R.id.window_label);
                assertTrue(label.getText().toString(),label.getText().toString().matches("Tydzień · do \\S+ [0-9]{2}:[0-9]{2}"));
                assertEquals("Single limits rely on the header",android.view.View.GONE,windows.getChildAt(0).findViewById(R.id.window_percent).getVisibility());
                assertEquals(android.graphics.Color.parseColor("#ffd166"),barPixel(codex,0.05f));
                assertEquals(UsageWidget.TRACK,barPixel(codex,0.92f));
                assertUnclipped(codex.findViewById(R.id.provider_name));
                assertUnclipped(label);
                android.view.View router=rowTwo.getChildAt(1);
                assertEquals(android.view.View.GONE,router.findViewById(R.id.provider_value).getVisibility());
                assertEquals(android.view.View.GONE,router.findViewById(R.id.windows).getVisibility());
                assertEquals(android.view.View.VISIBLE,router.findViewById(R.id.balance_block).getVisibility());
                assertEquals("0.41",((TextView)router.findViewById(R.id.balance_amount)).getText().toString());
                assertEquals("USD",((TextView)router.findViewById(R.id.balance_currency)).getText().toString());
                assertUnclipped(router.findViewById(R.id.balance_amount));
                assertUnclipped(router.findViewById(R.id.balance_currency));
            });
            ViewGroup rowThree=showRow(view[0],2);
            getInstrumentation().runOnMainSync(()->{
                assertEquals(2,rowThree.getChildCount());
                android.view.View green=rowThree.getChildAt(0);
                assertEquals(android.view.View.GONE,green.findViewById(R.id.provider_value).getVisibility());
                assertEquals(android.view.View.GONE,green.findViewById(R.id.windows).getVisibility());
                assertEquals(android.view.View.VISIBLE,green.findViewById(R.id.balance_block).getVisibility());
                assertEquals("GreenPT · moje",((TextView)green.findViewById(R.id.provider_name)).getText().toString());
                assertEquals("0.95",((TextView)green.findViewById(R.id.balance_amount)).getText().toString());
                assertEquals("EUR",((TextView)green.findViewById(R.id.balance_currency)).getText().toString());
                assertTrue(((TextView)green.findViewById(R.id.spend_line)).getText().toString().contains("wydane 0.00001815 EUR"));
                TextView status=green.findViewById(R.id.provider_updated);
                assertEquals(android.view.View.VISIBLE,status.getVisibility());
                assertTrue(status.getText().toString().contains("nieaktualne · brak środków · stan "));
                assertUnclipped(green.findViewById(R.id.balance_amount));
                assertUnclipped(green.findViewById(R.id.balance_currency));
                assertUnclipped(green.findViewById(R.id.provider_name));
                android.view.View other=rowThree.getChildAt(1);
                assertEquals("GreenPT · dodatkowe",((TextView)other.findViewById(R.id.provider_name)).getText().toString());
                assertEquals("10.00",((TextView)other.findViewById(R.id.balance_amount)).getText().toString());
                assertUnclipped(other.findViewById(R.id.balance_amount));
                assertUnclipped(other.findViewById(R.id.balance_currency));
                assertUnclipped(other.findViewById(R.id.provider_name));
                TextView readings=view[0].findViewById(R.id.readings);
                assertTrue(readings.getText().toString().startsWith("Najwyższe zużycie: 100%"));
                assertEquals(android.graphics.Color.parseColor("#ff7078"),readings.getCurrentTextColor());
            });
            String agText=Api.render(new JSONObject("{\"meters\":["+antigravity()+"]}"));
            assertTrue(agText,agText.contains("Gemini · tydzień 88% zużyte"));
            assertTrue(agText,agText.contains("Argon · tydzień 0% zużyte"));
            assertFalse(agText,agText.toLowerCase(java.util.Locale.ROOT).contains("pozosta"));
            assertEquals(Intent.ACTION_VIEW,UsageWidget.websiteIntent().getAction());
            assertEquals("https://szymon.archea.dev",UsageWidget.websiteIntent().getDataString());
            ViewGroup clickRow=showRow(view[0],0);
            getInstrumentation().runOnMainSync(()->{
                assertEquals("Recycled rows do not duplicate cards",2,clickRow.getChildCount());
                assertUnclipped(clickRow.getChildAt(0).findViewById(R.id.provider_value));
                assertUnclipped(clickRow.getChildAt(1).findViewById(R.id.provider_value));
                assertFalse("Widget background must not open T3",view[0].findViewById(R.id.widget_root).hasOnClickListeners());
                assertTrue("Title is linked",view[0].findViewById(R.id.title).hasOnClickListeners());
                assertNotNull("Provider rows are linked",((android.widget.ListView)view[0].findViewById(R.id.cards)).getOnItemClickListener());
                android.view.View refresh=view[0].findViewById(R.id.refresh);
                assertTrue("Refresh touch target is at least 48dp",refresh.getHeight()>=Math.round(48*context.getResources().getDisplayMetrics().density));
                assertTrue("Refresh is linked",refresh.hasOnClickListeners());
            });
            ViewGroup visibleBalances=showRow(view[0],2);
            getInstrumentation().runOnMainSync(()->{
                assertEquals("Recycled balances do not duplicate cards",2,visibleBalances.getChildCount());
                assertUnclipped(visibleBalances.getChildAt(0).findViewById(R.id.balance_amount));
                assertUnclipped(visibleBalances.getChildAt(1).findViewById(R.id.balance_amount));
            });
            android.graphics.Bitmap screenshot=getInstrumentation().getUiAutomation().takeScreenshot();
            try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(context.getExternalFilesDir(null),"widget.png"))) {
                screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
            }
            RefreshJob.cancel(context);
            waitForRefresh(view[0],false,10000);
            // A local invalid URL fails immediately without depending on an external API or connectivity.
            Secrets.save(context,"{\"url\":\"http://example.com\",\"username\":\"usage\",\"password\":\"test-secret\"}");
            getInstrumentation().runOnMainSync(()->assertTrue(view[0].findViewById(R.id.refresh).performClick()));
            waitForRefresh(view[0],true,3000);
            waitForRefresh(view[0],false,10000);
            assertEquals("A failed refresh retains the cards",snapshot,context.getSharedPreferences("usage",Context.MODE_PRIVATE).getString("snapshot",""));
            getInstrumentation().runOnMainSync(()->{
                String failure=((TextView)view[0].findViewById(R.id.readings)).getText().toString();
                assertTrue(failure,failure.startsWith("Nie udało się odświeżyć."));
                assertTrue("A failed refresh names its cause: "+failure,failure.endsWith("(HTTPS required)"));
                assertEquals("Odśwież",((TextView)view[0].findViewById(R.id.refresh_label)).getText().toString());
                assertFalse("Refresh keeps the settings activity open",activity.isFinishing());
            });
        } finally {
            host.deleteAppWidgetId(widgetId);host.stopListening();RefreshJob.cancel(context);
            getInstrumentation().runOnMainSync(activity::finish);
        }
    }
    private ViewGroup showRow(AppWidgetHostView view,int position) throws Exception {
        android.widget.ListView list=view.findViewById(R.id.cards);
        getInstrumentation().runOnMainSync(()->list.setSelection(position));
        long deadline=android.os.SystemClock.elapsedRealtime()+30000;
        while(android.os.SystemClock.elapsedRealtime()<deadline) {
            final ViewGroup[] found=new ViewGroup[1];
            getInstrumentation().runOnMainSync(()->{
                int index=position-list.getFirstVisiblePosition();
                if(index>=0 && index<list.getChildCount()) {
                    ViewGroup row=list.getChildAt(index).findViewById(R.id.card_row);
                    String expected=position==0?"Claude":position==1?"Codex":"GreenPT · moje";
                    if(row!=null && row.getChildCount()>0) {
                        TextView label=row.getChildAt(0).findViewById(R.id.provider_name);
                        if(label!=null && expected.equals(label.getText().toString()))found[0]=row;
                    }
                }
            });
            if(found[0]!=null && found[0].getChildCount()>0 && found[0].getWidth()>0)return found[0];
            Thread.sleep(50);
        }
        final StringBuilder debug=new StringBuilder();
        getInstrumentation().runOnMainSync(()->{
            debug.append(" count=").append(list.getCount()).append(" children=").append(list.getChildCount()).append(" size=").append(list.getWidth()).append("x").append(list.getHeight());
            describeViews(list,debug);
        });
        throw new AssertionError("Widget row "+position+" did not load;"+debug);
    }
    private void assertNoRemainingWording(android.view.View view) {
        if(view instanceof TextView) {
            String text=((TextView)view).getText().toString();
            if(view.getVisibility()==android.view.View.VISIBLE) assertFalse(text,text.toLowerCase(java.util.Locale.ROOT).contains("pozosta"));
        }
        if(view instanceof ViewGroup) for(int i=0;i<((ViewGroup)view).getChildCount();i++) assertNoRemainingWording(((ViewGroup)view).getChildAt(i));
    }
    private void describeViews(android.view.View view,StringBuilder debug) {
        debug.append("\n").append(view.getClass().getSimpleName()).append(" id=").append(view.getId()).append(" size=").append(view.getWidth()).append("x").append(view.getHeight());
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)describeViews(((ViewGroup)view).getChildAt(i),debug);
    }
    private void assertUnclipped(TextView text) {
        android.text.Layout layout=text.getLayout();
        String id=text.getId()==android.view.View.NO_ID ? "no-id" : text.getResources().getResourceEntryName(text.getId());
        assertNotNull("Text is laid out: "+id,layout);
        assertEquals("All text is laid out: "+id,text.getText().length(),layout.getLineEnd(layout.getLineCount()-1));
        int available=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight();
        for(int line=0;line<layout.getLineCount();line++) {
            String detail=id+" line "+line+" \""+text.getText().subSequence(layout.getLineStart(line),layout.getLineEnd(line))+"\" lineWidth="+layout.getLineWidth(line)+" lineMax="+layout.getLineMax(line)+" available="+available+" layoutWidth="+layout.getWidth()+" textSizePx="+text.getTextSize()+" density="+text.getResources().getDisplayMetrics().density+" text=\""+text.getText()+"\"";
            assertEquals("No ellipsis: "+detail,0,layout.getEllipsisCount(line));
            assertTrue("Text fits the width: "+detail,layout.getLineWidth(line)<=available+1);
        }
        assertTrue("Text fits the height: "+id+" layoutHeight="+layout.getHeight()+" available="+(text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom()),layout.getHeight()<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom());
    }
    private void waitForRefresh(AppWidgetHostView view,boolean loading,long timeout) throws Exception {
        long deadline=android.os.SystemClock.elapsedRealtime()+timeout;
        while(android.os.SystemClock.elapsedRealtime()<deadline) {
            final boolean[] matches=new boolean[1];
            getInstrumentation().runOnMainSync(()->{
                boolean visible=view.findViewById(R.id.refresh_progress).getVisibility()==android.view.View.VISIBLE;
                String label=((TextView)view.findViewById(R.id.refresh_label)).getText().toString();
                matches[0]=visible==loading && label.equals(loading?"Odświeżanie…":"Odśwież");
            });
            if(matches[0])return;
            Thread.sleep(20);
        }
        fail("Refresh did not enter "+(loading?"loading":"idle")+" state");
    }
    static String antigravity() {
        return "{\"id\":\"antigravity\",\"label\":\"Antigravity · Gemini\",\"windows\":[{\"label\":\"gemini-weekly\",\"usedPercent\":87.5,\"resetsAt\":\"2026-11-29T08:59:36Z\"},{\"label\":\"gemini-5h\",\"usedPercent\":100,\"resetsAt\":\"2026-11-22T13:59:36Z\"},{\"label\":\"gemini-argon-wtu-weekly\",\"usedPercent\":0,\"resetsAt\":\"2026-11-29T08:59:36Z\"}],\"balance\":null,\"spend\":null,\"updatedAt\":\"2026-11-22T09:00:00Z\",\"stale\":false,\"error\":null}";
    }
    static String antigravityUsed(int used) {
        return "{\"id\":\"antigravity\",\"label\":\"Antigravity · Gemini\",\"windows\":[{\"label\":\"gemini-weekly\",\"usedPercent\":"+used+",\"resetsAt\":null}],\"balance\":null,\"spend\":null,\"updatedAt\":\"2026-11-22T09:00:00Z\",\"stale\":false,\"error\":null}";
    }
    static String meter(String name,int percent) {
        return "{\"label\":\""+name+"\",\"windows\":[{\"label\":\"weekly\",\"usedPercent\":"+percent+",\"resetsAt\":\"2026-10-07T07:51:00Z\"}],\"balance\":null,\"updatedAt\":\"2026-10-02T00:00:00Z\",\"stale\":false}";
    }
    static String claude() {
        return "{\"label\":\"Claude\",\"windows\":[{\"label\":\"5h\",\"usedPercent\":9,\"resetsAt\":\"2026-11-05T12:50:00Z\"},{\"label\":\"weekly\",\"usedPercent\":3,\"resetsAt\":\"2026-11-09T23:00:00Z\"},{\"label\":\"fable\",\"usedPercent\":82.5,\"resetsAt\":\"2026-11-10T12:00:00Z\"}],\"balance\":null,\"updatedAt\":\"2026-11-05T10:00:00Z\",\"stale\":false,\"error\":null}";
    }
    static String balance() {
        return "{\"label\":\"OpenRouter\",\"windows\":[],\"balance\":{\"amount\":0.41,\"currency\":\"USD\"},\"updatedAt\":\"2026-10-02T00:00:00Z\",\"stale\":false}";
    }
    static String greenpt() {
        return "{\"label\":\"GreenPT · moje\",\"windows\":[],\"balance\":{\"amount\":0.947014864,\"currency\":\"EUR\"},\"spend\":{\"amount\":0.00001815,\"currency\":\"EUR\",\"from\":\"2026-09-12T12:00:00Z\",\"until\":\"2026-10-12T12:00:00Z\",\"calls\":2,\"models\":[{\"model\":\"glm-5.3-flash\",\"amount\":0.00001815,\"calls\":2}]},\"updatedAt\":\"2026-10-12T12:05:00Z\",\"stale\":true,\"error\":\"provider_http_402\"}";
    }
    static String secondGreenpt() {
        return "{\"label\":\"GreenPT · dodatkowe\",\"windows\":[],\"balance\":{\"amount\":9.99998185,\"currency\":\"EUR\"},\"updatedAt\":\"2026-10-12T12:05:00Z\",\"stale\":false}";
    }
    static int barPixel(android.view.View card,float fraction) {
        android.view.ViewGroup windows=card.findViewById(R.id.windows);
        android.widget.ImageView meter=windows.getChildAt(0).findViewById(R.id.meter);
        android.graphics.Bitmap bitmap=((android.graphics.drawable.BitmapDrawable)meter.getDrawable()).getBitmap();
        int x=Math.max(0,Math.min(bitmap.getWidth()-1,Math.round((bitmap.getWidth()-1)*fraction)));
        return bitmap.getPixel(x,bitmap.getHeight()/2);
    }
    public void testThresholdsAndResetFormat() throws Exception {
        for(int p:new int[]{0,79,80,99,100,101})assertEquals(p>=100?2:p>=80?1:0,Api.level(new JSONObject(meter("Codex",p))));
        assertEquals("10.2%",Api.percentLabel(10.24));
        assertEquals("80%",Api.percentLabel(80));
        assertEquals("5 h",Api.windowLabel("5h"));
        java.util.TimeZone previous=java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
            assertEquals("środa, 07:51",Api.resetLabel(java.time.Instant.parse("2026-10-07T07:51:00Z")));
            assertTrue(Api.shortResetLabel(java.time.Instant.parse("2026-10-07T07:51:00Z")),Api.shortResetLabel(java.time.Instant.parse("2026-10-07T07:51:00Z")).matches("\\S+ 07:51"));
            assertEquals("sesja wygasła",Api.errorLabel("auth_expired"));
            assertEquals("źródło offline",Api.errorLabel("source_offline"));
            assertEquals("HTTP 401",Api.failureReason(new Exception("HTTP 401")));
            assertEquals("brak sieci lub DNS",Api.failureReason(new java.net.UnknownHostException("usage.example")));
            assertEquals("przekroczony czas",Api.failureReason(new java.net.SocketTimeoutException()));
            assertEquals("błąd TLS",Api.failureReason(new javax.net.ssl.SSLHandshakeException("x")));
            assertEquals("JSONException",Api.failureReason(new org.json.JSONException("secret body")));
            org.json.JSONArray meters=new org.json.JSONObject("{\"meters\":[{\"label\":\"Codex\",\"windows\":[{\"label\":\"weekly\",\"usedPercent\":10.24,\"resetsAt\":null}],\"balance\":null,\"updatedAt\":\"2026-10-04T05:04:00Z\",\"stale\":false}]}").getJSONArray("meters");
            assertEquals("Najwyższe zużycie: 10% · stan 05:04",Api.summary(meters));
            assertEquals(0,Api.worstLevel(new org.json.JSONArray("["+balance()+"]")));
            // Antigravity usedPercent is already consumption (100 - remaining); it is never inverted again.
            String mixed="["+meter("Claude",86)+","+meter("Codex",30)+","+antigravityUsed(0)+"]";
            assertEquals("Najwyższe zużycie: 86% · stan 09:00",Api.summary(new org.json.JSONArray(mixed)));
            assertEquals(1,Api.worstLevel(new org.json.JSONArray(mixed)));
            assertEquals("Najwyższe zużycie: 0% · stan 09:00",Api.summary(new org.json.JSONArray("["+antigravityUsed(0)+"]")));
            assertEquals(0,Api.worstLevel(new org.json.JSONArray("["+antigravityUsed(0)+"]")));
            for(int used:new int[]{0,50,79,80,99,100}) assertEquals(used>=100?2:used>=80?1:0,Api.level(new JSONObject(antigravityUsed(used))));
            android.graphics.Bitmap low=UsageWidget.meterBitmap(100,8,UsageWidget.ACCENT,2);
            android.graphics.Bitmap high=UsageWidget.meterBitmap(100,8,UsageWidget.ACCENT,12);
            assertEquals(UsageWidget.ACCENT,low.getPixel(2,4));
            assertEquals(UsageWidget.TRACK,low.getPixel(30,4));
            assertEquals(UsageWidget.ACCENT,high.getPixel(8,4));
            assertEquals(UsageWidget.TRACK,high.getPixel(30,4));
            assertEquals(UsageWidget.TRACK,UsageWidget.meterBitmap(100,8,UsageWidget.ACCENT,0).getPixel(2,4));
            assertEquals(UsageWidget.WARNING,UsageWidget.meterBitmap(100,8,UsageWidget.WARNING,80).getPixel(40,4));
            assertEquals(UsageWidget.TRACK,UsageWidget.meterBitmap(100,8,UsageWidget.WARNING,80).getPixel(92,4));
            assertEquals(UsageWidget.CRITICAL,UsageWidget.meterBitmap(100,8,UsageWidget.CRITICAL,100).getPixel(96,4));
        }
        finally { java.util.TimeZone.setDefault(previous); }
    }
}
