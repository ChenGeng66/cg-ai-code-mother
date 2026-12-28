package com.cg.cgaicodemother.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cg.cgaicodemother.common.PageResult;
import com.cg.cgaicodemother.context.UserContext;
import com.cg.cgaicodemother.dto.UserLoginDTO;
import com.cg.cgaicodemother.dto.UserRegisterDTO;
import com.cg.cgaicodemother.dto.UserUpdateDTO;
import com.cg.cgaicodemother.entity.User;
import com.cg.cgaicodemother.exception.BusinessException;
import com.cg.cgaicodemother.exception.ErrorCode;
import com.cg.cgaicodemother.mapper.UserMapper;
import com.cg.cgaicodemother.vo.LoginVO;
import com.cg.cgaicodemother.vo.UserVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 用户模块业务逻辑
 */
@Slf4j
@Service
public class UserService {

    public static final String ROLE_USER = "user";
    public static final String ROLE_ADMIN = "admin";

    private static final long MAX_AVATAR_SIZE = 2L * 1024 * 1024;
    private static final Set<String> ALLOWED_AVATAR_EXT = Set.of("jpg", "jpeg", "png", "webp", "gif");
    private static final String AVATAR_URL_PREFIX = "/api/files/avatar/";

    private final UserMapper userMapper;
    private final SessionService sessionService;
    private final String uploadDir;

    public UserService(UserMapper userMapper, SessionService sessionService,
                       @org.springframework.beans.factory.annotation.Value("${app.upload.dir:./uploads}") String uploadDir) {
        this.userMapper = userMapper;
        this.sessionService = sessionService;
        this.uploadDir = uploadDir;
    }

    /**
     * 用户注册：账号唯一（大小写不敏感）、密码 BCrypt 加密、角色强制 user、默认昵称=账号
     */
    public UserVO register(UserRegisterDTO dto) {
        if (!dto.getUserPassword().equals(dto.getCheckPassword())) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "两次输入的密码不一致");
        }
        // 账号唯一预检（MySQL utf8mb4_unicode_ci 排序规则大小写不敏感；@TableLogic 自动过滤已删用户）
        Long count = userMapper.selectCount(new QueryWrapper<User>()
                .eq("userAccount", dto.getUserAccount()));
        if (count != null && count > 0) {
            throw new BusinessException(ErrorCode.ACCOUNT_EXIST);
        }

        User user = new User();
        user.setUserAccount(dto.getUserAccount());
        user.setUserPassword(BCrypt.hashpw(dto.getUserPassword()));
        user.setUserName(dto.getUserAccount());
        user.setUserRole(ROLE_USER);
        user.setIsDelete(0);
        // 并发同账号由唯一索引兜底，DuplicateKeyException 由全局异常处理器转 40901
        userMapper.insert(user);
        User saved = userMapper.selectById(user.getId());
        return UserVO.from(saved != null ? saved : user);
    }

    /**
     * 用户登录：账号或密码错误统一返回 40101；成功后创建 Redis 会话并返回不透明 token
     */
    public LoginVO login(UserLoginDTO dto) {
        User user = userMapper.selectOne(new QueryWrapper<User>()
                .eq("userAccount", dto.getUserAccount()));
        if (user == null || !BCrypt.checkpw(dto.getUserPassword(), user.getUserPassword())) {
            throw new BusinessException(ErrorCode.LOGIN_ERROR);
        }
        String token = sessionService.createSession(user.getId());
        return new LoginVO(token, UserVO.from(user));
    }

    /**
     * 获取当前登录用户（拦截器已查库写入 UserContext）
     */
    public UserVO getCurrentUser() {
        User user = UserContext.getUser();
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        return UserVO.from(user);
    }

    /**
     * 修改当前用户资料（只改昵称/简介/头像 URL，字段为 null 表示不修改）
     */
    public UserVO updateProfile(UserUpdateDTO dto) {
        Long userId = requireLoginUserId();
        User update = new User();
        update.setId(userId);
        update.setUserName(dto.getUserName());
        update.setUserProfile(dto.getUserProfile());
        update.setUserAvatar(dto.getUserAvatar());
        if (dto.getUserName() == null && dto.getUserProfile() == null && dto.getUserAvatar() == null) {
            return UserVO.from(userMapper.selectById(userId));
        }
        userMapper.updateById(update);
        User latest = userMapper.selectById(userId);
        if (latest == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        return UserVO.from(latest);
    }

    /**
     * 上传头像：≤2MB、扩展名白名单 + 图片魔数校验、UUID 重命名存储、回写用户头像 URL
     *
     * @return 可匿名访问的头像 URL
     */
    public String uploadAvatar(MultipartFile file) {
        Long userId = requireLoginUserId();
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请选择要上传的头像文件");
        }
        if (file.getSize() > MAX_AVATAR_SIZE) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "头像不能超过 2MB");
        }
        String originalFilename = file.getOriginalFilename();
        String ext = extractExtension(originalFilename);
        if (ext == null || !ALLOWED_AVATAR_EXT.contains(ext)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "仅支持 jpg/jpeg/png/webp/gif 格式的图片");
        }
        try {
            byte[] bytes = file.getBytes();
            if (!isAllowedImageMagic(bytes)) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件内容不是有效的图片");
            }
            Path avatarDir = Paths.get(uploadDir, "avatar").toAbsolutePath().normalize();
            Files.createDirectories(avatarDir);
            String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            Files.write(avatarDir.resolve(filename), bytes);

            String avatarUrl = AVATAR_URL_PREFIX + filename;
            User update = new User();
            update.setId(userId);
            update.setUserAvatar(avatarUrl);
            userMapper.updateById(update);

            User current = UserContext.getUser();
            if (current != null) {
                current.setUserAvatar(avatarUrl);
            }
            return avatarUrl;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            log.error("保存头像文件失败, userId={}", userId, e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "头像保存失败，请稍后重试");
        }
    }

    /**
     * 管理员：分页搜索用户（keyword 模糊匹配账号/昵称，userRole 精确筛选，id 倒序）
     */
    public PageResult<UserVO> listUsers(String keyword, String userRole, long pageNum, long pageSize) {
        if (pageNum < 1) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "页码必须大于等于 1");
        }
        if (pageSize < 1 || pageSize > 50) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "每页条数须为 1~50");
        }
        String kw = StrUtil.trim(keyword);
        String role = StrUtil.trim(userRole);
        if (StrUtil.isNotBlank(role) && !ROLE_USER.equals(role) && !ROLE_ADMIN.equals(role)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "用户角色只能是 user 或 admin");
        }
        QueryWrapper<User> wrapper = new QueryWrapper<>();
        if (StrUtil.isNotBlank(kw)) {
            wrapper.and(w -> w.like("userAccount", kw).or().like("userName", kw));
        }
        wrapper.eq(StrUtil.isNotBlank(role), "userRole", role);
        wrapper.orderByDesc("id");

        Page<User> page = userMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<UserVO> records = page.getRecords().stream().map(UserVO::from).toList();
        return new PageResult<>(page.getTotal(), records);
    }

    /**
     * 管理员：逻辑删除普通用户（admin 不可删），并把账号改写为「原名#del{id}」释放原名
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        User target = userMapper.selectById(id);
        if (target == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
        if (ROLE_ADMIN.equals(target.getUserRole())) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        int rows = userMapper.logicDeleteById(id);
        if (rows == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR);
        }
    }

    private Long requireLoginUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.NOT_LOGIN_ERROR);
        }
        return userId;
    }

    private static String extractExtension(String filename) {
        if (StrUtil.isBlank(filename)) {
            return null;
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return null;
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 按文件头魔数判断是否为允许的图片类型（jpg/png/gif/webp）
     */
    private static boolean isAllowedImageMagic(byte[] b) {
        if (b == null || b.length < 12) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return true;
        }
        // GIF: GIF87a / GIF89a
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return true;
        }
        // WEBP: RIFF....WEBP
        return b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }
}
