package de.dhbw.photoalbum.ui;

import de.dhbw.photoalbum.application.AddPhotoCommand;
import de.dhbw.photoalbum.application.AlbumDetails;
import de.dhbw.photoalbum.application.AlbumSummary;
import de.dhbw.photoalbum.application.PhotoPage;
import de.dhbw.photoalbum.application.PhotoView;
import de.dhbw.photoalbum.application.SourceRef;
import de.dhbw.photoalbum.application.error.AlbumNotFound;
import de.dhbw.photoalbum.application.error.PersistenceError;
import de.dhbw.photoalbum.application.error.PhotoNotFound;
import de.dhbw.photoalbum.application.error.StorageError;
import de.dhbw.photoalbum.application.service.AlbumApplicationService;
import de.dhbw.photoalbum.application.service.PhotoApplicationService;
import de.dhbw.photoalbum.application.usecase.AddPhotoUseCase;
import de.dhbw.photoalbum.application.usecase.DeleteAlbumUseCase;
import de.dhbw.photoalbum.application.usecase.ManageAlbumsUseCase;
import de.dhbw.photoalbum.application.usecase.ManagePhotosUseCase;
import de.dhbw.photoalbum.domain.AlbumFull;
import de.dhbw.photoalbum.domain.DuplicatePhoto;
import de.dhbw.photoalbum.domain.SortOrder;
import de.dhbw.photoalbum.domain.ValidationError;
import de.dhbw.photoalbum.domain.VersionConflict;
import de.dhbw.photoalbum.infrastructure.FileAlbumRepository;
import de.dhbw.photoalbum.infrastructure.FileImageFactsInspector;
import de.dhbw.photoalbum.infrastructure.FilePhotoStorage;
import de.dhbw.photoalbum.infrastructure.FileTrashStorage;
import de.dhbw.photoalbum.infrastructure.Sha256ImageHasher;
import de.dhbw.photoalbum.infrastructure.StagingArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

public final class Main {
    private final ManageAlbumsUseCase albums;
    private final DeleteAlbumUseCase deletions;
    private final ManagePhotosUseCase photos;
    private final AddPhotoUseCase photoImports;
    private final JFrame window = new JFrame("Photo Album");
    private final DefaultListModel<AlbumSummary> albumModel = new DefaultListModel<>();
    private final JList<AlbumSummary> albumList = new JList<>(albumModel);
    private final DefaultListModel<PhotoView> photoModel = new DefaultListModel<>();
    private final JList<PhotoView> photoList = new JList<>(photoModel);
    private final JLabel albumDescription = new JLabel(" ");
    private final JButton loadMoreButton = new JButton("Weitere Fotos laden");
    private final JButton createButton = new JButton("Album erstellen");
    private final JButton renameButton = new JButton("Umbenennen");
    private final JButton editDescriptionButton = new JButton("Beschreibung bearbeiten");
    private final JButton deleteAlbumButton = new JButton("Album löschen");
    private final JButton addPhotoButton = new JButton("Foto hinzufügen");
    private final JButton editPhotoButton = new JButton("Titel / Beschreibung");
    private final JButton removePhotoButton = new JButton("Foto entfernen");
    private final JButton refreshButton = new JButton("Aktualisieren");
    private int photoOffset;
    private boolean hasMorePhotos;

    private Main(ManageAlbumsUseCase albums, DeleteAlbumUseCase deletions,
                 ManagePhotosUseCase photos, AddPhotoUseCase photoImports) {
        this.albums = Objects.requireNonNull(albums);
        this.deletions = Objects.requireNonNull(deletions);
        this.photos = Objects.requireNonNull(photos);
        this.photoImports = Objects.requireNonNull(photoImports);
    }

    public static void main(String[] args) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            System.out.println("Die Benutzeroberfläche benötigt eine grafische Umgebung.");
            return;
        }

        Clock clock = Clock.systemUTC();
        Path dataDirectory = Path.of(System.getProperty("user.home"), ".photo-album")
            .toAbsolutePath().normalize();
        FileAlbumRepository albumRepository = new FileAlbumRepository(dataDirectory);
        StagingArea staging = new StagingArea(dataDirectory);
        staging.removeLeftovers();
        FileTrashStorage trash = new FileTrashStorage(
            dataDirectory, albumRepository, clock, Duration.ofDays(30)
        );
        trash.recover();
        FilePhotoStorage photoStorage = new FilePhotoStorage(
            dataDirectory, staging, albumRepository, trash, clock
        );
        AlbumApplicationService albumService =
            new AlbumApplicationService(albumRepository, photoStorage, clock);
        PhotoApplicationService photoService = new PhotoApplicationService(
            albumRepository, photoStorage,
            new FileImageFactsInspector(staging), new Sha256ImageHasher(staging)
        );

        SwingUtilities.invokeLater(() ->
            new Main(albumService, albumService, photoService, photoService).createWindow()
        );
    }

    private void createWindow() {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setLayout(new BorderLayout());

        JToolBar toolbar = new JToolBar();
        toolbar.setFloatable(false);
        toolbar.add(createButton);
        toolbar.add(renameButton);
        toolbar.add(editDescriptionButton);
        toolbar.add(deleteAlbumButton);
        toolbar.addSeparator();
        toolbar.add(addPhotoButton);
        toolbar.add(editPhotoButton);
        toolbar.add(removePhotoButton);
        toolbar.addSeparator();
        toolbar.add(refreshButton);

        albumList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        albumList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                JLabel label = (JLabel) super.getListCellRendererComponent(
                    list, value, index, selected, focused
                );
                if (value instanceof AlbumSummary album) {
                    label.setText(album.name() + " (" + album.photoCount() + " Fotos)");
                }
                return label;
            }
        });

        photoList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        photoList.setFixedCellHeight(76);
        photoList.setCellRenderer(new PhotoRenderer());
        photoList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateActionState();
            }
        });

        JPanel photoPanel = new JPanel(new BorderLayout());
        albumDescription.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        photoPanel.add(albumDescription, BorderLayout.NORTH);
        photoPanel.add(new JScrollPane(photoList), BorderLayout.CENTER);
        loadMoreButton.setVisible(false);
        photoPanel.add(loadMoreButton, BorderLayout.SOUTH);

        JSplitPane content = new JSplitPane(
            JSplitPane.HORIZONTAL_SPLIT,
            new JScrollPane(albumList),
            photoPanel
        );
        content.setDividerLocation(260);

        window.add(toolbar, BorderLayout.NORTH);
        window.add(content, BorderLayout.CENTER);
        window.setSize(1000, 650);
        window.setMinimumSize(new Dimension(760, 480));
        window.setLocationRelativeTo(null);

        createButton.addActionListener(event -> createAlbum());
        renameButton.addActionListener(event -> renameAlbum());
        editDescriptionButton.addActionListener(event -> editAlbumDescription());
        deleteAlbumButton.addActionListener(event -> deleteAlbum());
        addPhotoButton.addActionListener(event -> addPhoto());
        editPhotoButton.addActionListener(event -> editPhotoMetadata());
        removePhotoButton.addActionListener(event -> removePhoto());
        refreshButton.addActionListener(event -> refreshAlbums());
        loadMoreButton.addActionListener(event -> loadMorePhotos());
        albumList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                refreshSelectedAlbum();
            }
        });

        refreshAlbums();
        window.setVisible(true);
    }

    private void refreshAlbums() {
        runAction(() -> {
            UUID selectedId = selectedAlbum() == null ? null : selectedAlbum().id();
            List<AlbumSummary> list = albums.listAlbums();
            albumModel.clear();
            list.forEach(albumModel::addElement);
            if (!list.isEmpty()) {
                int selectedIndex = -1;
                if (selectedId != null) {
                    for (int index = 0; index < albumModel.size(); index++) {
                        if (albumModel.get(index).id().equals(selectedId)) {
                            selectedIndex = index;
                            break;
                        }
                    }
                }
                if (selectedIndex < 0) {
                    albumList.setSelectedIndex(0);
                } else {
                    albumList.setSelectedIndex(selectedIndex);
                }
            } else {
                albumDescription.setText("Noch keine Alben vorhanden.");
                photoModel.clear();
                updateActionState();
            }
        });
    }

    private void refreshSelectedAlbum() {
        runAction(() -> {
            AlbumSummary selected = selectedAlbum();
            if (selected == null) {
                albumDescription.setText(" ");
                photoModel.clear();
                updateActionState();
                return;
            }
            AlbumDetails details = albums.getAlbum(selected.id());
            int selectedIndex = albumList.getSelectedIndex();
            if (selectedIndex >= 0) {
                albumModel.setElementAt(details.summary(), selectedIndex);
            }
            albumDescription.setText("<html><b>" + escape(details.summary().name()) +
                "</b><br>" + escape(details.description() == null || details.description().isBlank()
                    ? "Keine Beschreibung" : details.description()) + "</html>");
            photoOffset = 0;
            photoModel.clear();
            loadPhotoPage();
            updateActionState();
        });
    }

    private void loadMorePhotos() {
        runAction(this::loadPhotoPage);
    }

    private void loadPhotoPage() {
        AlbumSummary selected = selectedAlbum();
        if (selected == null) {
            return;
        }
        PhotoPage page = photos.listPhotos(selected.id(), photoOffset, 100, SortOrder.NEWEST_FIRST);
        for (PhotoView photo : page.previews()) {
            photoModel.addElement(photo);
        }
        photoOffset = page.offset() + page.previews().size();
        hasMorePhotos = page.hasMore();
        loadMoreButton.setVisible(hasMorePhotos);
    }

    private void createAlbum() {
        JTextArea name = textArea("");
        JTextArea description = textArea("");
        Object[] fields = {new JLabel("Name:"), name,
            new JLabel("Beschreibung:"), description};
        if (JOptionPane.showConfirmDialog(window, fields, "Album erstellen",
            JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            runAction(() -> {
                albums.createAlbum(name.getText(), description.getText());
                refreshAlbums();
            });
        }
    }

    private void renameAlbum() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        String name = JOptionPane.showInputDialog(window, "Neuer Name:", selected.name());
        if (name != null) {
            runAction(() -> {
                AlbumDetails latest = albums.getAlbum(selected.id());
                albums.renameAlbum(selected.id(), name, latest.summary().version());
                refreshAlbums();
            });
        }
    }

    private void editAlbumDescription() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        runAction(() -> {
            AlbumDetails details = albums.getAlbum(selected.id());
            JTextArea description = textArea(details.description());
            if (JOptionPane.showConfirmDialog(window, description, "Albumbeschreibung",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                albums.editAlbumDescription(selected.id(), description.getText(),
                    details.summary().version());
                refreshSelectedAlbum();
            }
        });
    }

    private void deleteAlbum() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        runAction(() -> {
            AlbumSummary preview = deletions.requestDeletion(selected.id());
            int result = JOptionPane.showConfirmDialog(window,
                "Soll das Album \"" + preview.name() + "\" mit " + preview.photoCount()
                    + " Fotos gelöscht werden? Die Fotos werden in den Papierkorb verschoben.",
                "Album löschen", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result == JOptionPane.OK_OPTION) {
                deletions.confirmDeletion(preview.id(), preview.version());
                refreshAlbums();
            }
        });
    }

    private void addPhoto() {
        AlbumSummary selected = requireSelectedAlbum();
        if (selected == null) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileFilter(new FileNameExtensionFilter(
            "Foto (JPG, JPEG, PNG, SVG)", "jpg", "jpeg", "png", "svg"
        ));
        if (chooser.showOpenDialog(window) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        JTextArea title = textArea("");
        JTextArea description = textArea("");
        Object[] fields = {new JLabel("Fototitel:"), title,
            new JLabel("Fotobeschreibung:"), description};
        if (JOptionPane.showConfirmDialog(window, fields, "Fotodetails",
            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        File[] files = chooser.getSelectedFiles();
        for (File file : files) {
            String finalTitle = files.length == 1
                ? title.getText()
                : fileNameWithoutExtension(file.getName());
            runAction(() -> photoImports.addPhoto(new AddPhotoCommand(
                selected.id(), new SourceRef(file.toURI()), finalTitle, description.getText()
            )));
        }
        refreshSelectedAlbum();
    }

    private void editPhotoMetadata() {
        AlbumSummary album = requireSelectedAlbum();
        PhotoView photo = photoList.getSelectedValue();
        if (album == null || photo == null) {
            showSelectionMessage();
            return;
        }
        runAction(() -> {
            AlbumDetails details = albums.getAlbum(album.id());
            JTextArea title = textArea(photo.title());
            JTextArea description = textArea(photo.description() == null ? "" : photo.description());
            Object[] fields = {new JLabel("Titel:"), title,
                new JLabel("Beschreibung:"), description};
            if (JOptionPane.showConfirmDialog(window, fields, "Foto bearbeiten",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                photos.editPhotoMetadata(album.id(), photo.id(), title.getText(),
                    description.getText(), details.summary().version());
                refreshSelectedAlbum();
            }
        });
    }

    private void removePhoto() {
        AlbumSummary album = requireSelectedAlbum();
        PhotoView photo = photoList.getSelectedValue();
        if (album == null || photo == null) {
            showSelectionMessage();
            return;
        }
        int result = JOptionPane.showConfirmDialog(window,
            "Soll das Foto \"" + photo.title() + "\" entfernt werden?",
            "Foto entfernen", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (result == JOptionPane.OK_OPTION) {
            runAction(() -> {
                AlbumDetails details = albums.getAlbum(album.id());
                photos.removePhoto(album.id(), photo.id(), details.summary().version());
                refreshSelectedAlbum();
            });
        }
    }

    private void updateActionState() {
        boolean albumSelected = selectedAlbum() != null;
        boolean photoSelected = photoList.getSelectedValue() != null;
        renameButton.setEnabled(albumSelected);
        editDescriptionButton.setEnabled(albumSelected);
        deleteAlbumButton.setEnabled(albumSelected);
        addPhotoButton.setEnabled(albumSelected);
        editPhotoButton.setEnabled(albumSelected && photoSelected);
        removePhotoButton.setEnabled(albumSelected && photoSelected);
    }

    private void showSelectionMessage() {
        JOptionPane.showMessageDialog(window,
            "Bitte wählen Sie zuerst ein Album und gegebenenfalls ein Foto aus.",
            "Keine Auswahl", JOptionPane.INFORMATION_MESSAGE);
    }

    private AlbumSummary requireSelectedAlbum() {
        AlbumSummary selected = selectedAlbum();
        if (selected == null) {
            showSelectionMessage();
        }
        return selected;
    }

    private AlbumSummary selectedAlbum() {
        return albumList.getSelectedValue();
    }

    private JTextArea textArea(String value) {
        JTextArea area = new JTextArea(value);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setColumns(30);
        area.setRows(3);
        return area;
    }

    private void runAction(Runnable action) {
        try {
            action.run();
        } catch (ValidationError | DuplicatePhoto | AlbumFull | VersionConflict
                 | AlbumNotFound | PhotoNotFound | PersistenceError | StorageError error) {
            JOptionPane.showMessageDialog(window, error.getMessage(),
                "Aktion konnte nicht ausgeführt werden", JOptionPane.ERROR_MESSAGE);
        } catch (RuntimeException error) {
            JOptionPane.showMessageDialog(window,
                "Die Aktion ist fehlgeschlagen: " + message(error),
                "Fehler", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String message(RuntimeException error) {
        return error.getMessage() == null || error.getMessage().isBlank()
            ? "Bitte Eingaben prüfen." : error.getMessage();
    }

    private static String fileNameWithoutExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private final class PhotoRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(
                list, value, index, selected, focused
            );
            if (!(value instanceof PhotoView photo)) {
                return label;
            }
            String description = photo.description() == null || photo.description().isBlank()
                ? "Keine Beschreibung" : photo.description();
            label.setText("<html><b>" + escape(photo.title()) + "</b><br>"
                + escape(description) + "</html>");
            label.setIconTextGap(12);
            label.setIcon(loadIcon(photo));
            label.setBackground(selected ? list.getSelectionBackground() : Color.WHITE);
            return label;
        }

        private ImageIcon loadIcon(PhotoView photo) {
            if (photo.previewRef() == null) {
                return placeholderIcon("SVG");
            }
            AlbumSummary album = selectedAlbum();
            if (album == null) {
                return placeholderIcon("Foto");
            }
            try {
                byte[] bytes = photos.readPreview(album.id(), photo.previewRef());
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image == null) {
                    return placeholderIcon("Foto");
                }
                BufferedImage scaled = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = scaled.createGraphics();
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.drawImage(image, 0, 0, 64, 64, null);
                graphics.dispose();
                return new ImageIcon(scaled);
            } catch (IOException | RuntimeException error) {
                return placeholderIcon("Foto");
            }
        }

        private ImageIcon placeholderIcon(String text) {
            BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setColor(new Color(220, 220, 220));
            graphics.fillRect(0, 0, 64, 64);
            graphics.setColor(Color.DARK_GRAY);
            graphics.drawString(text, 18, 36);
            graphics.dispose();
            return new ImageIcon(image);
        }
    }
}
