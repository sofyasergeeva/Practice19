package com.example.practice19;

import com.google.firebase.database.DataSnapshot;

public class User {

    private final String profileId;
    private final String name;
    private final String state;
    private final int stateSignal;
    private final String age;

    private User(String profileId, String name, String state, String age, int stateSignal) {
        this.profileId = profileId;
        this.name = name;
        this.state = state;
        this.age = age;
        this.stateSignal = stateSignal;
    }

    static User fromSnapshot(DataSnapshot snapshot) {
        String id = snapshot.getKey();
        Object name = snapshot.child(UserStaticInfo.NAME).getValue();
        if (id == null || !snapshot.exists()) return null;
        Object state = snapshot.child(UserStaticInfo.STATE).getValue();
        Object age = snapshot.child(UserStaticInfo.AGE).getValue();
        Object signal = snapshot.child("stateSignal").getValue();
        return new User(id, name instanceof String ? (String) name : "",
                state instanceof String ? (String) state : "",
                age instanceof Number || age instanceof String ? String.valueOf(age) : "",
                signal instanceof Number ? ((Number) signal).intValue() : -1);
    }

    public String getProfileId() {
        return profileId;
    }

    public int getStateSignal() {
        return stateSignal;
    }

    public String getName() {
        return name;
    }

    public String getState() {
        return state;
    }

    public String getAge() {
        return age;
    }
}
