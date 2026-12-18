package app.tally.expenses;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

/** A glanceable view of upcoming planner items; the page remains the source of truth. */
public class PlannerWidget extends AppWidgetProvider {
    private static final String PREFS = "tally_widget";

    static void refresh(Context ctx) {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(ctx, PlannerWidget.class));
        if (ids == null) return;
        for (int id : ids) manager.updateAppWidget(id, build(ctx));
    }

    @Override public void onUpdate(Context ctx, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, build(ctx));
    }

    private static RemoteViews build(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_planner);
        String first = "", second = "";
        try {
            JSONObject data = new JSONObject(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", "{}"));
            JSONArray items = data.optJSONArray("items");
            if (items != null && items.length() > 0) first = line(items.optJSONObject(0));
            if (items != null && items.length() > 1) second = line(items.optJSONObject(1));
        } catch (Exception ignored) { }
        boolean hasFirst = !first.isEmpty();
        v.setTextViewText(R.id.pw_item1, hasFirst ? first : ctx.getString(R.string.pw_empty));
        v.setTextViewText(R.id.pw_item2, second);
        v.setViewVisibility(R.id.pw_item2, second.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
        v.setContentDescription(R.id.pw_item1, hasFirst ? first : ctx.getString(R.string.pw_empty));

        v.setOnClickPendingIntent(R.id.pw_body, PendingIntent.getActivity(ctx, 610,
                MainActivity.openIntent(ctx, "planner"), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.pw_task, PendingIntent.getActivity(ctx, 611,
                MainActivity.openIntent(ctx, "planner:task"), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.pw_event, PendingIntent.getActivity(ctx, 612,
                MainActivity.openIntent(ctx, "planner:event"), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    private static String line(JSONObject item) {
        if (item == null) return "";
        String title = item.optString("title", "").trim();
        String when = item.optString("when", "").trim();
        if (title.isEmpty()) return "";
        return when.isEmpty() ? title : title + " · " + when;
    }
}
