package com.fantasy.library.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class LibraryStats implements Serializable {

    private long favoriteCount;
    private long playlistCount;
    private long playlistSongCount;
}
