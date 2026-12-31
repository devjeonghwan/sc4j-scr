// The prelude of ScrControlApi: the objects memory, view and simulation, declared in scr-control.d.ts. The functions of the host are taken
// here; each returns its result or a refusal with a code, which becomes an error.
(function () {
    'use strict';

    const {
        scrReadMemory, scrReadMemoryBytes, scrFindMemory, scrCenterView, scrMapToWindow, scrWindowToMap, scrScreenToWindow, scrGetFrame,
        scrGetStateHash
    } = globalThis;

    const check = result => {
        if (typeof result !== 'object' || result === null || result.code === undefined) {
            return result;
        }

        const {message, ...members} = result;

        throw Object.assign(new Error(message), members);
    };

    const toPoint = result => {
        const [x, y] = check(result);

        return {x, y};
    };

    const define = (name, members) => Object.defineProperty(globalThis, name, {value: Object.freeze(members)});

    define('memory', {
        read: address => check(scrReadMemory(address)),
        readBytes: (address, length) => Uint8Array.fromBase64(check(scrReadMemoryBytes(address, length))),
        find: (pattern, from, to) => check(scrFindMemory(Array.from(pattern), from, to))
    });

    define('view', {
        centerOn: (x, y) => {
            check(scrCenterView(x, y));
        },
        toWindow: (x, y) => toPoint(scrMapToWindow(x, y)),
        toMap: (x, y) => toPoint(scrWindowToMap(x, y)),
        screenToWindow: (x, y) => toPoint(scrScreenToWindow(x, y))
    });

    define('simulation', {
        getFrame: () => check(scrGetFrame()),
        getStateHash: () => check(scrGetStateHash())
    });
})();
