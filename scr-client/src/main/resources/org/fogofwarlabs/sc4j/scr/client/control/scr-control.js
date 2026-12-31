// The prelude of ScrControlApi. It converts the byte arrays of the object memory, which scr-control.d.ts declares: the host function returns
// bytes as Base64 and accepts a pattern only as an array.
(function () {
    'use strict';

    const {readBytes, find} = memory;

    Object.assign(memory, {
        readBytes: (address, length) => Uint8Array.fromBase64(readBytes(address, length)),
        find: (pattern, from, to) => find(Array.from(pattern), from, to)
    });
})();
