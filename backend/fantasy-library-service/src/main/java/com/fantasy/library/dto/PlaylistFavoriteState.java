package com.fantasy.library.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 歌单收藏状态（SVC-04）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PlaylistFavoriteState implements Serializable {

    private boolean favorited;
    private long favoriteCount;
}
