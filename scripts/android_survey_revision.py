"""Stable profile stamps for byte-equivalent survey outputs across APK updates."""


def equivalent(revision):
    # Adding 0100 to title admission changed the survey source hash. The same 0400 dump
    # still generates the same rows. Only this exact set of sources and hooks is equivalent.
    if revision == "fa281d27b450920503aa8e344872a339c3efc266f357f01fd90f9906bbb2e090":
        return "1aa4a878e9c2ca0eec6ec78847f673cfc1c1690afec084c1553c6dfa9e548e05"
    return revision
