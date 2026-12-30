package rw.itunda.jason

// For the device tests: start guidance or a ride, and say where the phone is.

internal fun MapActivity.tryGuide(spot: Spot, by: By) {
    navigator.pretending = true
    guide(spot, by)
}

internal fun MapActivity.tryRide(trip: Trip) {
    navigator.pretending = true
    rideAlong(trip)
}

internal fun MapActivity.stopGuide() = navigator.stop()

internal val MapActivity.card get() = sheet

internal fun MapActivity.pretend(lat: Double, lon: Double, meters: Float = 5f) =
    navigator.at(android.location.Location("test").apply { latitude = lat; longitude = lon; accuracy = meters })

internal val MapActivity.guidance get() = navigator.words
