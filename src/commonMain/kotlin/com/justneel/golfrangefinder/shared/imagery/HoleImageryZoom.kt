package com.justneel.golfrangefinder.shared.imagery

/**
 * The zoom of the aerial image drawn behind a hole. At zoom 19 a pixel is about a quarter of a meter. The imagery
 * providers have no more detail than that in most places, and zoom 20 and beyond only enlarges it.
 */
const val HOLE_IMAGERY_ZOOM = 19

/**
 * The zoom of the image of the whole course, which the phone draws behind the hole images so a walk between holes has
 * a map under it. It's coarser than a hole image: a pixel is about half a meter. A large course is drawn at a lower zoom, so the image stays a manageable size.
 */
const val OVERVIEW_IMAGERY_ZOOM = 18

/** The "hole" the phone saves the image of the whole course under, next to the images of the holes. */
const val OVERVIEW_IMAGERY_REF = 0
