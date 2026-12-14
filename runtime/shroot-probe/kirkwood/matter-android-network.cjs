"use strict";

const fs = require("node:fs");
const os = require("node:os");
const { syncBuiltinESMExports } = require("node:module");
const nativeInterfaces = os.networkInterfaces;

os.networkInterfaces = function networkInterfaces() {
    try {
        return nativeInterfaces();
    } catch (error) {
        if (error.code !== "ERR_SYSTEM_ERROR" ||
            error.info?.syscall !== "uv_interface_addresses" ||
            ![1, 13].includes(error.info.errno)) {
            throw error;
        }
        return JSON.parse(fs.readFileSync("/casa-matter/interfaces.json", "utf8"));
    }
};
syncBuiltinESMExports();
