package com.coviespark.meetpilot;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;

/** Create a group, join one with an invite code, and see who is in it. */
public class GroupsFragment extends Fragment {

    private static final DiffUtil.ItemCallback<Group> GROUP_DIFF = new DiffUtil.ItemCallback<Group>() {
        @Override
        public boolean areItemsTheSame(@NonNull Group a, @NonNull Group b) {
            return a.id.equals(b.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull Group a, @NonNull Group b) {
            return a.name.equals(b.name) && a.memberIds.equals(b.memberIds)
                    && a.members.equals(b.members);
        }
    };

    private GroupAdapter adapter;
    private TextView subtitle;
    private View empty;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_groups, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ((TextView) view.findViewById(R.id.header_title)).setText("Groups");
        subtitle = view.findViewById(R.id.header_subtitle);
        empty = view.findViewById(R.id.group_empty);

        RecyclerView list = view.findViewById(R.id.group_list);
        adapter = new GroupAdapter();
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);

        view.findViewById(R.id.btn_create_group).setOnClickListener(v -> askGroupName());
        view.findViewById(R.id.btn_join_group).setOnClickListener(v -> askInviteCode());

        Repository.get(requireContext()).groups.observe(getViewLifecycleOwner(), groups -> {
            adapter.submitList(new ArrayList<>(groups));
            empty.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
            subtitle.setText(groups.isEmpty() ? "Share meetings with your class or team"
                    : groups.size() + (groups.size() == 1 ? " group" : " groups"));
        });
    }

    private void toast(String message, int length) {
        if (getContext() != null) {
            Toast.makeText(getContext(), message, length).show();
        }
    }

    private View inputView(String hint, EditText[] holder) {
        View content = getLayoutInflater().inflate(R.layout.dialog_input, null);
        ((TextInputLayout) content.findViewById(R.id.til_input)).setHint(hint);
        holder[0] = content.findViewById(R.id.et_input);
        return content;
    }

    private void askGroupName() {
        final EditText[] field = new EditText[1];
        View content = inputView("Group name, e.g. ND1 Computer Science", field);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("New group")
                .setView(content)
                .setPositiveButton("Create", (d, w) -> {
                    String name = field[0].getText().toString().trim();
                    if (name.isEmpty()) {
                        toast("Enter a group name.", Toast.LENGTH_SHORT);
                        return;
                    }
                    Repository.get(requireContext()).createGroup(name)
                            .addOnSuccessListener(v -> toast("Group created. Open it to share the invite code.",
                                    Toast.LENGTH_LONG))
                            .addOnFailureListener(e -> toast(Repository.friendlyError(e), Toast.LENGTH_LONG));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void askInviteCode() {
        final EditText[] field = new EditText[1];
        View content = inputView("Invite code", field);
        field[0].setFilters(new InputFilter[]{new InputFilter.AllCaps(), new InputFilter.LengthFilter(6)});
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Join a group")
                .setView(content)
                .setPositiveButton("Join", (d, w) -> {
                    String code = field[0].getText().toString().trim();
                    if (code.length() < 6) {
                        toast("Invite codes have 6 characters.", Toast.LENGTH_SHORT);
                        return;
                    }
                    Repository.get(requireContext()).joinGroup(code)
                            .addOnSuccessListener(v -> toast("You joined the group.", Toast.LENGTH_SHORT))
                            .addOnFailureListener(e -> toast(Repository.friendlyError(e), Toast.LENGTH_LONG));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showGroup(final Group group) {
        final Repository repo = Repository.get(requireContext());
        final boolean owner = group.ownerId.equals(repo.currentUid());
        StringBuilder message = new StringBuilder();
        message.append("Invite code: ").append(group.code).append("\n\nMembers (")
                .append(group.memberCount()).append(")");
        for (String name : group.memberNames()) {
            message.append("\n• ").append(name);
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(group.name)
                .setMessage(message.toString())
                .setPositiveButton("Share invite", (d, w) -> {
                    String text = "Join \"" + group.name + "\" on MeetPilot. Open the Groups tab, tap \"Join with code\" "
                            + "and enter: " + group.code;
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share invite"));
                })
                .setNegativeButton(owner ? "Delete group" : "Leave group", (d, w) -> confirmLeave(group, owner))
                .setNeutralButton("Close", null)
                .show();
    }

    private void confirmLeave(final Group group, final boolean owner) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(owner ? "Delete \"" + group.name + "\"?" : "Leave \"" + group.name + "\"?")
                .setMessage(owner
                        ? "The group and all of its meetings will be removed for every member."
                        : "You will stop receiving this group's meetings.")
                .setPositiveButton(owner ? "Delete" : "Leave", (d, w) -> {
                    Repository repo = Repository.get(requireContext());
                    (owner ? repo.deleteGroup(group) : repo.leaveGroup(group))
                            .addOnFailureListener(e -> toast(Repository.friendlyError(e), Toast.LENGTH_LONG));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private class GroupAdapter extends ListAdapter<Group, GroupAdapter.VH> {

        GroupAdapter() {
            super(GROUP_DIFF);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_group, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final Group g = getItem(position);
            holder.name.setText(g.name);
            boolean owner = g.ownerId.equals(Repository.get(holder.itemView.getContext()).currentUid());
            holder.role.setText(owner ? "Owner" : "Member");
            holder.info.setText(g.memberCount() + (g.memberCount() == 1 ? " member" : " members"));
            holder.code.setText("INVITE CODE  " + g.code);
            holder.itemView.setOnClickListener(v -> showGroup(g));
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView name;
            final TextView role;
            final TextView info;
            final TextView code;

            VH(@NonNull View v) {
                super(v);
                name = v.findViewById(R.id.group_name);
                role = v.findViewById(R.id.group_role);
                info = v.findViewById(R.id.group_info);
                code = v.findViewById(R.id.group_code);
            }
        }
    }
}
