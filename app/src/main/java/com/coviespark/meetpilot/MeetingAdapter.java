package com.coviespark.meetpilot;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Shows each scheduled meeting as a card. Uses DiffUtil so only the cards that changed are
 * redrawn, and a lightweight "tick" update keeps the countdown fresh without rebinding everything.
 */
public class MeetingAdapter extends ListAdapter<Meeting, MeetingAdapter.VH> {

    public interface Listener {
        void onOpen(Meeting meeting);

        /** The "more" button or a tap on the card: edit, share, record, delete... */
        void onMore(Meeting meeting);
    }

    /** Payload that asks a card to refresh only its countdown. */
    public static final Object TICK = new Object();

    private static final long URGENT_MS = 15 * 60_000L;

    private static final DiffUtil.ItemCallback<Meeting> DIFF = new DiffUtil.ItemCallback<Meeting>() {
        @Override
        public boolean areItemsTheSame(@NonNull Meeting a, @NonNull Meeting b) {
            return a.id.equals(b.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull Meeting a, @NonNull Meeting b) {
            return a.sameSchedule(b) && a.groupName.equals(b.groupName)
                    && a.ownerName.equals(b.ownerName);
        }
    };

    private final Listener listener;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("EEE, d MMM yyyy 'at' h:mm a", Locale.getDefault());

    public MeetingAdapter(Listener listener) {
        super(DIFF);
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
        final Meeting meeting = getItem(position);
        holder.title.setText(meeting.label());
        String when = dateFormat.format(new Date(meeting.startMillis));
        if (meeting.isGroup() && !meeting.ownerName.isEmpty()) {
            when = when + "  ·  by " + meeting.ownerName;
        }
        holder.time.setText(when);
        if (meeting.isGroup() && !meeting.groupName.isEmpty()) {
            holder.group.setText(meeting.groupName);
            holder.group.setVisibility(View.VISIBLE);
            holder.spacer.setVisibility(View.GONE);
        } else {
            holder.group.setVisibility(View.GONE);
            holder.spacer.setVisibility(View.VISIBLE);
        }
        bindStatus(holder, meeting);
        holder.open.setOnClickListener(v -> listener.onOpen(meeting));
        holder.more.setOnClickListener(v -> listener.onMore(meeting));
        holder.itemView.setOnClickListener(v -> listener.onMore(meeting));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(TICK)) {
            bindStatus(holder, getItem(position));
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    private void bindStatus(VH holder, Meeting meeting) {
        long diff = meeting.startMillis - System.currentTimeMillis();
        holder.status.setText(describe(diff));
        boolean urgent = diff <= URGENT_MS;
        holder.status.setBackgroundResource(urgent ? R.drawable.bg_pill_urgent : R.drawable.bg_pill_status);
        holder.status.setTextColor(ContextCompat.getColor(holder.itemView.getContext(),
                urgent ? R.color.on_accent_container : R.color.on_primary_container));
    }

    static String describe(long diffMillis) {
        if (diffMillis <= 0) {
            return "Started";
        }
        long totalMinutes = diffMillis / 60000;
        if (totalMinutes < 1) {
            return "Starting now";
        }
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
        final TextView group;
        final View spacer;
        final View open;
        final View more;

        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.meeting_title);
            time = itemView.findViewById(R.id.meeting_time);
            status = itemView.findViewById(R.id.meeting_status);
            group = itemView.findViewById(R.id.meeting_group);
            spacer = itemView.findViewById(R.id.spacer);
            open = itemView.findViewById(R.id.button_open);
            more = itemView.findViewById(R.id.button_more);
        }
    }
}
