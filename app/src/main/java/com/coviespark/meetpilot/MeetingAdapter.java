package com.coviespark.meetpilot;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Shows each scheduled meeting as a card in the channel feed. */
public class MeetingAdapter extends RecyclerView.Adapter<MeetingAdapter.VH> {

    public interface Listener {
        void onOpen(Meeting meeting);

        void onRemove(Meeting meeting);

        /** The "More" button or a tap on the card: edit, calendar, record... */
        void onMore(Meeting meeting);
    }

    private final List<Meeting> items;
    private final Listener listener;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("EEE, d MMM yyyy 'at' h:mm a", Locale.getDefault());

    public MeetingAdapter(List<Meeting> items, Listener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_meeting, parent, false);
        return new VH(view);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        final Meeting meeting = items.get(position);
        holder.title.setText(meeting.label());
        String when = dateFormat.format(new Date(meeting.startMillis));
        holder.time.setText(meeting.title.isEmpty() ? when : when + "  \u00B7  " + meeting.code);
        holder.status.setText(describe(meeting.startMillis - System.currentTimeMillis()));
        holder.open.setOnClickListener(v -> listener.onOpen(meeting));
        holder.remove.setOnClickListener(v -> listener.onRemove(meeting));
        holder.more.setOnClickListener(v -> listener.onMore(meeting));
        holder.itemView.setOnClickListener(v -> listener.onMore(meeting));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static String describe(long diffMillis) {
        if (diffMillis <= 0) {
            return "Meeting time reached";
        }
        long totalMinutes = diffMillis / 60000;
        long days = totalMinutes / (60 * 24);
        long hours = (totalMinutes / 60) % 24;
        long minutes = totalMinutes % 60;
        StringBuilder sb = new StringBuilder("Starts in ");
        if (days > 0) {
            sb.append(days).append("d ");
        }
        if (days > 0 || hours > 0) {
            sb.append(hours).append("h ");
        }
        sb.append(minutes).append("m");
        return sb.toString();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView time;
        final TextView status;
        final View open;
        final View remove;
        final View more;

        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.meeting_title);
            time = itemView.findViewById(R.id.meeting_time);
            status = itemView.findViewById(R.id.meeting_status);
            open = itemView.findViewById(R.id.button_open);
            remove = itemView.findViewById(R.id.button_remove);
            more = itemView.findViewById(R.id.button_more);
        }
    }
}
