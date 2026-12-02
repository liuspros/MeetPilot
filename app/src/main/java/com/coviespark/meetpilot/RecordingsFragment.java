package com.coviespark.meetpilot;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lists the meeting audio recorded on this phone, with play, share and delete. */
public class RecordingsFragment extends Fragment {

    private final List<File> files = new ArrayList<>();
    private RecordingAdapter adapter;
    private View banner;
    private View empty;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_recordings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ((TextView) view.findViewById(R.id.header_title)).setText("Recordings");
        ((TextView) view.findViewById(R.id.header_subtitle)).setText("Meeting audio saved on this phone");
        banner = view.findViewById(R.id.rec_banner);
        empty = view.findViewById(R.id.rec_empty);

        RecyclerView list = view.findViewById(R.id.rec_list);
        adapter = new RecordingAdapter();
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);

        view.findViewById(R.id.rec_stop).setOnClickListener(v -> {
            requireContext().startService(new Intent(requireContext(), RecorderService.class)
                    .setAction(RecorderService.ACTION_STOP));
            handler.postDelayed(this::refresh, 1200);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            refresh();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        handler.removeCallbacksAndMessages(null);
    }

    private void refresh() {
        if (!isAdded() || banner == null) {
            return;
        }
        files.clear();
        File[] found = RecorderService.recordingsDir(requireContext()).listFiles();
        if (found != null) {
            Arrays.sort(found, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.compare(b.lastModified(), a.lastModified());
                }
            });
            files.addAll(Arrays.asList(found));
        }
        adapter.notifyDataSetChanged();
        empty.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
        banner.setVisibility(RecorderService.isRecording() ? View.VISIBLE : View.GONE);
    }

    private void open(File file, boolean share) {
        Context context = requireContext();
        Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
        Intent intent;
        if (share) {
            intent = Intent.createChooser(new Intent(Intent.ACTION_SEND)
                    .setType("audio/mp4")
                    .putExtra(Intent.EXTRA_STREAM, uri), "Share recording");
        } else {
            intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "audio/mp4");
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, "No app found to do that.", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDelete(final File file) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete recording?")
                .setMessage(file.getName())
                .setPositiveButton("Delete", (d, w) -> {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private class RecordingAdapter extends RecyclerView.Adapter<RecordingAdapter.VH> {
        private final SimpleDateFormat format = new SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault());

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_recording, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final File file = files.get(position);
            holder.name.setText(file.getName());
            holder.info.setText(format.format(new Date(file.lastModified())) + "  ·  "
                    + Formatter.formatShortFileSize(holder.itemView.getContext(), file.length()));
            holder.play.setOnClickListener(v -> open(file, false));
            holder.share.setOnClickListener(v -> open(file, true));
            holder.delete.setOnClickListener(v -> confirmDelete(file));
        }

        @Override
        public int getItemCount() {
            return files.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView name;
            final TextView info;
            final View play;
            final View share;
            final View delete;

            VH(@NonNull View v) {
                super(v);
                name = v.findViewById(R.id.rec_name);
                info = v.findViewById(R.id.rec_info);
                play = v.findViewById(R.id.rec_play);
                share = v.findViewById(R.id.rec_share);
                delete = v.findViewById(R.id.rec_delete);
            }
        }
    }
}
