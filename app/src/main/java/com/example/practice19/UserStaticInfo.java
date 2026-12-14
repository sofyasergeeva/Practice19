package com.example.practice19;

public class UserStaticInfo {

    public final static String USERS_SIGN_IN_INFO = "UsersSignInInfo";
    public final static String USERS_PROFILE_INFO = "UsersProfileInfo";
    public final static String LOGIN = "login";
    public final static String PASSWORD = "password";
    public final static String PROFILE_ID = "profileId";
    public final static String NAME = "name";
    public final static String AGE = "age";
    public final static String STATE = "state";
    public static final String DATABASE_URL =
            "https://practice19-sofya-default-rtdb.europe-west1.firebasedatabase.app";

    public static String profileId;

    static boolean ownsProfile(String id) {
        return id != null && id.matches("[^.#$\\[\\]/\\p{Cntrl}]+") && id.equals(profileId);
    }
}
