package app.tally.expenses;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.widget.RemoteViews;

/** Compact shortcuts to the most-used Tally actions. */
public class TallyActionsWidget extends AppWidgetProvider {
    static void refresh(Context ctx) {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(ctx, TallyActionsWidget.class));
        if (ids == null) return;
        for (int id : ids) manager.updateAppWidget(id, build(ctx));
    }

    @Override public void onUpdate(Context ctx, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, build(ctx));
    }

    private static RemoteViews build(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_actions);
        bind(ctx, v, R.id.aw_expense, 620, "add:out");
        bind(ctx, v, R.id.aw_income, 621, "add:in");
        bind(ctx, v, R.id.aw_transfer, 622, "add:tr");
        bind(ctx, v, R.id.aw_task, 623, "planner:task");
        bind(ctx, v, R.id.aw_event, 624, "planner:event");
        return v;
    }

    private static void bind(Context ctx, RemoteViews v, int view, int request, String action) {
        v.setOnClickPendingIntent(view, PendingIntent.getActivity(ctx, request,
                MainActivity.openIntent(ctx, action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }
}
